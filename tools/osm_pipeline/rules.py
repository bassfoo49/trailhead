"""Which OSM ways enter the network, and what their tags say about access.

Change RULES_VERSION whenever a change here can alter the output.
"""
import re

RULES_VERSION = "2"

CORE = {"footway", "path", "track", "pedestrian", "steps", "bridleway", "cycleway", "corridor"}
LIFECYCLE = {"proposed", "planned", "construction", "abandoned", "disused", "razed", "demolished"}
MINOR_SERVICE = {"parking_aisle", "driveway", "drive-through"}
UNPAVED = {"unpaved", "gravel", "fine_gravel", "compacted", "dirt", "earth", "ground", "grass",
           "mud", "sand", "pebblestone", "rock", "woodchips"}
FOOT_POSITIVE = {"yes", "designated", "permissive", "official"}

FOREST_REF = re.compile(r"(?:^|;)\s*(?:NF|FR|FS|USFS)[ -]?\d", re.I)
FOREST_NAME = re.compile(r"\b(?:NF|FR|FS)[ -]?\d|\bforest (?:service )?(?:road|route)\b", re.I)

# Timber and resource-land road numbers: one or two letters, four digits, optional suffix
# (e.g. "CG1500", "B-1000 Road"). The whole name or ref value must match. Public route and
# street-grid prefixes are not resource roads.
RESOURCE_ROAD = re.compile(
    r"(?!(?:SR|US|CR|NE|NW|SE|SW)(?![A-Z]))[A-Z]{1,2}[ -]?\d{4}[A-Z]?(?: (?:road|rd))?", re.I)

_RESTRICTED = {"private", "customers", "permit", "destination", "delivery", "agricultural",
               "forestry", "military", "residents", "members"}


def is_forest_road(tags):
    return bool(FOREST_REF.search(tags.get("ref", "")) or FOREST_NAME.search(tags.get("name", "")))


def has_resource_road_number(tags):
    return any(RESOURCE_ROAD.fullmatch(value.strip())
               for key in ("name", "ref") for value in tags.get(key, "").split(";"))


def include(tags):
    """Return (retained, rule or exclusion reason) for a way with a highway tag."""
    hw = tags.get("highway", "")
    if hw in LIFECYCLE:
        return False, f"lifecycle:{hw}"
    if hw in CORE:
        return True, f"core:{hw}"
    foot = tags.get("foot")
    if hw == "service":
        if tags.get("service") in MINOR_SERVICE and foot not in FOOT_POSITIVE:
            return False, "service:minor"
        return True, "service"
    forest = is_forest_road(tags)
    unpaved = tags.get("surface") in UNPAVED
    if hw in ("unclassified", "road"):
        if forest:
            return True, "road:forest_ref"
        if unpaved or "tracktype" in tags:
            return True, "road:unpaved"
        if foot in FOOT_POSITIVE:
            return True, "road:foot_tag"
    elif hw in ("residential", "living_street"):
        if forest:
            return True, "road:forest_ref"
        if foot == "designated":
            return True, "road:foot_designated"
    elif hw in ("tertiary", "secondary") and forest and unpaved:
        return True, "road:forest_unpaved"
    # Weakest evidence, so checked last; a paved or unfamiliar surface blocks it.
    if (hw in ("unclassified", "road", "residential")
            and ("surface" not in tags or unpaved) and has_resource_road_number(tags)):
        return True, "road:resource_number"
    return False, f"highway:{hw}"


def access(tags):
    """Return (status, deciding tag). `foot` overrides `access`; nothing is inferred
    from the highway class."""
    for key in ("foot", "access"):
        value = tags.get(key)
        if value is None:
            continue
        if value in FOOT_POSITIVE:
            status = "allowed"
        elif value == "discouraged":
            status = "discouraged"
        elif value in _RESTRICTED:
            status = "restricted"
        elif value in ("no", "use_sidepath"):
            status = "prohibited"
        else:
            status = "unknown"
        return status, f"{key}={value}"
    return "unknown", None


def foot_oneway(tags):
    """Only `oneway:foot` is trusted; plain `oneway` usually describes vehicles."""
    return {"yes": "forward", "-1": "backward"}.get(tags.get("oneway:foot"))


def ambiguous_oneway(tags):
    return (tags.get("highway") in {"footway", "path", "steps", "pedestrian"}
            and tags.get("oneway") in ("yes", "-1") and "oneway:foot" not in tags)


def has_conditional(tags):
    return any(k.endswith(":conditional") and k.split(":")[0] in ("access", "foot") for k in tags)


def lifecycle_flags(tags):
    return ",".join(sorted(k for k in LIFECYCLE if tags.get(k) not in (None, "no"))) or None

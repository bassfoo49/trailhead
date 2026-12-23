"""pyosmium adapter for the source interface described in network.py."""
import osmium

NODE_KEYS = ("barrier", "access", "foot", "ford", "locked")


def _tags(obj):
    return {t.k: t.v for t in obj.tags}


def _coord(location):
    # .x and .y are the integer 1e-7 degree values stored by OSM.
    return (location.y, location.x) if location.valid() else None


class PbfSource:
    def __init__(self, path):
        self.path = str(path)

    def highway_way_refs(self):
        ways = osmium.FileProcessor(self.path, osmium.osm.WAY) \
            .with_filter(osmium.filter.KeyFilter("highway"))
        for way in ways:
            yield way.id, _tags(way), [n.ref for n in way.nodes]

    def highway_ways(self):
        objects = osmium.FileProcessor(self.path) \
            .with_locations("flex_mem") \
            .with_filter(osmium.filter.EntityFilter(osmium.osm.WAY)) \
            .with_filter(osmium.filter.KeyFilter("highway"))
        for way in objects:
            yield (way.id, _tags(way), [n.ref for n in way.nodes],
                   [_coord(n.location) for n in way.nodes])

    def tagged_nodes(self):
        nodes = osmium.FileProcessor(self.path, osmium.osm.NODE) \
            .with_filter(osmium.filter.KeyFilter(*NODE_KEYS))
        for node in nodes:
            yield node.id, _tags(node), _coord(node.location)

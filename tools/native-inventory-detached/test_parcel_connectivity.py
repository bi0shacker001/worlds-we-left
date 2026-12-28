"""Independent exhaustive small-grid check of the faster flood-fill helper."""
import importlib.util
from pathlib import Path
import unittest

HERE=Path(__file__).resolve().parent
FILES=[HERE/'city-source/parcel_features11.py',
       HERE.parent/'youer-primary-native/src/main/resources/seed-planner/parcel_features11.py']


def reference(c,start):
    seen=set(start)&c; todo=list(seen)
    while todo:
        x,z=todo.pop()
        for t in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
            if t in c and t not in seen:
                seen.add(t);todo.append(t)
    return seen


class ExactConnectivity(unittest.TestCase):
    def test_all_small_grids_and_start_sets(self):
        grid=[(x,z) for x in range(-1,2) for z in range(-1,2)]
        self.assertEqual(FILES[0].read_bytes(),FILES[1].read_bytes())
        for path in FILES:
            spec=importlib.util.spec_from_file_location('parcel_features',path)
            module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
            for mask in range(1<<len(grid)):
                c={q for i,q in enumerate(grid) if mask&(1<<i)}
                for starts in (set(),{grid[0]},{grid[-1]},set(grid[::3]),{(999,999)}):
                    expected=reference(c,starts)
                    self.assertEqual(module.conn(c,starts),expected)
                    self.assertEqual(module.conn(frozenset(c),starts),expected)


if __name__=='__main__':unittest.main()

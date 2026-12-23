#!/usr/bin/env python3
"""Pure reusable wall geometry tests; no loader/native builds."""
import unittest
from perimeter_wall15 import envelope,contour,cyclic_grade,bounds_for,contains_occupied,repair_grade_cycle,retaining_solution
from wall_emit15 import pairpath,gate_grade_options
class Wall(unittest.TestCase):
 def test_closed_nonrectangular_seeded_sites(self):
  for dx,dz in ((0,0),(-234,55),(319,-902)):
   p={(x+dx,z+dz) for x in range(5,24) for z in range(3,17)}|{(x+dx,z+dz) for x in range(30,50) for z in range(25,45)}
   line=contour(envelope(p,12,1),12)
   self.assertEqual(len(line),len(set(line)))
   self.assertTrue(all(abs(a[0]-b[0])+abs(a[1]-b[1])==1 for a,b in zip(line,line[1:]+line[:1])))
 def test_cycle_grade(self):
  l=[(x,0) for x in range(20)];v={q:(65+(i%5),75,False) for i,q in enumerate(l)}
  h=cyclic_grade(l,v)
  self.assertTrue(all(abs(a-b)<=1 for a,b in zip(h,h[1:]+h[:1])))
  v[l[0]]=(90,90,False)
  self.assertIsNone(cyclic_grade(l,v))
 def test_real_two_lane_route(self):
  G={(x,z):70 for x in range(20) for z in range(20)}
  free=set(G)-{(8,z) for z in range(0,10)}
  R={(16,z) for z in range(14,18)};pair=[(1,1),(1,2)]
  path,mask=pairpath(pair,R,free,G)
  self.assertTrue(mask<=free)
  self.assertTrue(set(path[-1])<=R)
  self.assertTrue(all(abs(a[0]-b[0])+abs(a[1]-b[1])==1 for a,b in path))
 def test_support_guard(self):
  G={(x,z):70 for x in range(-3,4) for z in range(-3,4)};N={q:(y,'minecraft:grass_block',y,None,8) for q,y in G.items()}
  self.assertEqual(bounds_for((0,0),G,N,set()),(74,91,False))
  self.assertIsNone(bounds_for((0,0),G,N,{(2,2)}))
  N[0,0]=(50,'minecraft:sand',62,62,8)
  self.assertEqual(bounds_for((0,0),G,N,set()),(74,83,True))
 def test_local_deck_reroute_preserves_city(self):
  line=contour({(0,0),(1,0),(0,1),(1,1)},8)
  occupied={(6,6),(8,8),(10,10)}
  def limit(q):
   x,z=q
   if not -4<=x<=20 or not -4<=z<=20:return None
   if q in occupied:return None
   if q==(0,8):return (62,65,False)
   return (70,74,False)
  self.assertIsNone(cyclic_grade(line,{q:limit(q) for q in line}))
  repaired,count=repair_grade_cycle(line,limit,occupied)
  self.assertGreater(count,0)
  self.assertIsNotNone(cyclic_grade(repaired,{q:limit(q) for q in repaired}))
  self.assertTrue(contains_occupied(repaired,occupied))
 def test_exact_two_block_retaining_fix(self):
  line=contour({(0,0),(1,0),(0,1),(1,1)},8)
  low=(0,8);occupied={(7,7)}
  limits={q:(62,67,False) if q==low else (70,74,False) for q in line}
  self.assertIsNone(cyclic_grade(line,limits))
  def expanded(q,gap):
   a,b,c=limits[q];return a,b+gap,c
  h,exact,ext=retaining_solution(line,limits,expanded,occupied,2,8)
  self.assertEqual(ext,{low:2});self.assertIsNotNone(h)
  self.assertEqual(exact[low][1],69)
  self.assertTrue(all(abs(a-b)<=1 for a,b in zip(h,h[1:]+h[:1])))
 def test_local_paired_gate_grade(self):
  G={(x,z):70+(x%2) for x in range(2) for z in range(7)}
  self.assertEqual(gate_grade_options(set(G),G,[75]*10)[0],70)
  self.assertEqual(gate_grade_options(set(G),G,[71]*10),[])
  G[0,0]=75
  self.assertEqual(gate_grade_options(set(G),G,[80]*10),[])
if __name__=='__main__':unittest.main()

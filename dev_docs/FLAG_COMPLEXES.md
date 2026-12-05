# Flag complexes: implementation notes

`afield.geometry.topology.flag` (`FlagComplex.kt`), documented on `public/docs/flag_complexes.md`,
after arXiv:2611.37649 (Espinoza, Frías-Armenta, Hernández-Amador, Hernández-Hernández; CC BY 4.0).

- `FlagExamples` copies G14a and G13 from the paper's Table 1 ("higher neighbour" rows, read from the
  arXiv HTML). Tests pin their edge counts (44, 40) and the paper's claims: G14a acyclic over F2/F3 with
  zero deletable vertices or edges; G14a+{0,1} has edge link 8-12-5-10-13 and reduces; G13 is F2-acyclic
  with F3 Betti [1, 1, 1]. G14b, G14c, G13', G13'' are in the paper but not copied.
- Greedy reduction is not enough: on G14a+{0,1} the first deletable item is edge 0-1 itself, which
  returns to G14a. `FlagReducer.reduce` searches with a dead-end memo; `reduceGreedy` is kept to show it.
- `reduce` skips the search when the graph has F2 homology (deletions keep homotopy type). Without this,
  random sweeps of stuck 9-vertex graphs time out in a box.
- Homology is dense Gaussian elimination mod p over all cliques: fine for a few dozen vertices, not for
  large dense graphs. Memo tables in `FlagReducer` are global and unbounded.

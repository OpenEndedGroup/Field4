/*
The table. The same idea in three dimensions: closures of a point in space, or SolidSL solids, whose
numbers go into the buffer too. z is up and the table top is at z = 0.
*/
import afield.graphics.closures.*

prop<Closures3D>(table)
// the garden's buffer has binding 56, and "room" reads both
table = closures3DHere("table", binding = 55)

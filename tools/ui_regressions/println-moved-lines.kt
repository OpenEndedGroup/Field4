// The second version: one println, on line 4, run twice.
val a = 1
fun show(tag: String) {
    println("new-$tag")
}
show("one")
show("two")

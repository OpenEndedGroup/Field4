prop<Window>(window)
prop<Renderer>(renderer)

once.renderer {
    window = Window("Implicit Painting", false, Rect(60.0, 80.0, 900.0, 600.0))
    Renderer(window)
}
start(renderer::run)

import afield.app.protocol.*

// The same messages a turn sends (AiChatPanelStream), through the server and the page's own handler.
val owner = Box.context.get()!!
val before = "<<you>>\nHello\n"
fun toPage(message: Message) = _send(message, Regex.escape(owner.inside.filename))
toPage(Message("set-output").payload(Set_output(owner.id, "outputarea", "ai-chat", before + "<<ai>>\nOne", AiChatLive("served", 0, before.length))))
toPage(Message("ai-chat-append").payload(AiChatAppend(owner.id, "served", 1, 10, " two 😀")))
toPage(Message("ai-chat-append").payload(AiChatAppend(owner.id, "served", 2, 17, " three", done = true)))

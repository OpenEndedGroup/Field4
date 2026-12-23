import afield.ai.conversation.*

// No model request, and no history provider: an ordinary chat with one rewound branch.
val owner = Box.context.get()!!
fun addTurn(text: String) {
    val before = AiBoxConversation.read(owner)
    val after = "$before\n<<you>>\n$text\n<<ai>>\nDone."
    AiBoxConversation.write(owner, after)
    AiSessionTree.recordTurn(owner, before, after, AiSessionTree.TurnMeta(kind = "general", property = "code"))
}
addTurn("Draw a circle")
addTurn("Make it wider")
AiSessionTree.rewind(owner, 1, "Make it wider")
addTurn("Make it taller")
display("ai-chat", AiBoxConversation.read(owner))

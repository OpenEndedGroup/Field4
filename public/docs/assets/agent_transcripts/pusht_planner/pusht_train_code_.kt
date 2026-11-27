import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
Random play, then encoder + predictor trained on latent prediction with an
anti-collapse regulariser, on a worker (about a minute). The model is left in
`pushTModel` for boxes 3 and 4.
*/
display("main", "training the world model…")
go {
    val losses = ArrayList<Double>()
    val model = withContext(Dispatchers.Default) {
        trainLatentWorldModel(LatentTrainingOptions(onProgress = { _, p, _ -> losses += p }))
    }
    val check = withContext(Dispatchers.Default) { worldModelDiagnostics(model) }
    pushTModel = model
    showChart(
        Chart(title = "latent prediction loss", xLabel = "training step", yLabel = "loss")
            .line("smoothed", losses.indices.toList(), smooth(losses, 100.0)),
    )
    display(
        "main",
        "trained: latent/pose rank correlation %.2f, 10-step rollout error %.0f%%"
            .format(check.distanceCorrelation, 100 * check.relativeRolloutError),
    )
}

# Stair climb with tracking gaps

[Missing poses](../../agent_transcripts.md#motion_tree_stairs) replays
[the landmark recording](stairs.txt) from the repeated stair climb in
[*Ballet Mécanique* (1924), silent copy](https://www.youtube.com/watch?v=tOvnQ9Vqptw).
You can run it offline without a movie or a detector.

To reproduce the selection, start at 9 minutes 13 seconds and decode 60 seconds at
16 frames per second and 488 × 360 pixels. Run FieldCV’s `Pose(model="heavy")`
continuously on that minute. Keep frames 441 through 736 inclusive, counting from zero
at the start of the minute.

Each line contains space-separated `MediaPipeID,x,y` triples in pixels from the top left.
A dash means no observation. The selected IDs are 0, 7, 8, 11–16, 19, 20 and 23–32.
Omit points outside the image or below 0.2 visibility. This low threshold keeps
uncertain leg positions under the skirt, so expect some jumps around the knees and feet.

The [frame slider](../../motion_recordings.md#when-the-body-disappears) starts at 1.
In the supplied recording, frame 108, frames 137–142 and frames 168–184 have no pose.
These gaps let you see prediction, fading and retirement at the default settings.

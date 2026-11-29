"""Train the Push-T dynamics ensemble used by afield.ai.planning.PlanningModel.Ensemble.

Input: pusht_transitions.f32 written by PushTDatasetExport (20 float32 per transition:
state[8], action[2], next_state[8], episode, step). Output: pusht_ensemble.bin, read by
`EnsembleDynamics.load` in Kotlin.

The model works in the T's own frame: the pusher position, the action and the T's velocity are
rotated into the frame of the T as it is imagined at that step, and the network predicts the pose
change and next velocity in that frame. Motion is gated by a learned "does the T move" head, so
a pusher that is not touching the T cannot move it. It is trained open loop over 20 steps, the
planner's horizon, with every member seeing its own batches.

Reproduce (the committed model was trained this way on one RTX 4090, ~7 minutes):

    PUSHT_EXPORT=$PWD/out ./gradlew jvmTest --tests 'afield.ai.planning.PushTDatasetExport'
    # in a scratch directory with its own environment:
    uv init --bare && uv add torch numpy --index https://download.pytorch.org/whl/cu124 \
        --index-strategy unsafe-best-match
    uv run python train.py --data out/pusht_transitions.f32 --out pusht_ensemble.bin
    # copy pusht_ensemble.bin to public/docs/assets/pusht_planning/
"""
import argparse, struct, time
import numpy as np
import torch

p = argparse.ArgumentParser()
p.add_argument("--data", default="pusht_transitions.f32")
p.add_argument("--out", default="pusht_ensemble.bin")
p.add_argument("--members", type=int, default=5)
p.add_argument("--hidden", type=int, default=64)
p.add_argument("--horizon", type=int, default=20)
p.add_argument("--steps", type=int, default=20000)
p.add_argument("--batch", type=int, default=512)
p.add_argument("--lr", type=float, default=2e-3)
args = p.parse_args()
torch.manual_seed(0)
dev = "cuda"

raw = np.fromfile(args.data, dtype=np.float32).reshape(-1, 20)
ep, st = raw[:, 18].astype(np.int64), raw[:, 19].astype(np.int64)
H = args.horizon
ok = np.zeros(len(raw), bool)
ok[: len(raw) - H + 1] = (ep[H - 1:] == ep[: len(raw) - H + 1]) & (st[H - 1:] - st[: len(raw) - H + 1] == H - 1)
episodes = ep.max() + 1
held = ep >= int(episodes * 0.95)
train_starts = np.nonzero(ok & ~held)[0]
test_starts = np.nonzero(ok & held)[0]
print(f"{len(raw)} transitions, {len(train_starts)} train windows, {len(test_starts)} test windows", flush=True)
D = torch.tensor(raw[:, :18], device=dev)

MAX_STEP, DT = 0.05, 0.1
E, Hd = args.members, args.hidden
sizes = [7, Hd, Hd, 7]

def init(i, o):
    w = (torch.rand(E, i, o, device=dev) * 2 - 1) * (6 / (i + o)) ** 0.5
    return torch.nn.Parameter(w), torch.nn.Parameter(torch.zeros(E, 1, o, device=dev))
params = [init(sizes[k], sizes[k + 1]) for k in range(3)]
opt = torch.optim.Adam([t for pr in params for t in pr], lr=args.lr)

def net(x):  # x (E, B, 7)
    for k, (w, b) in enumerate(params):
        x = torch.baddbmm(b, x, w)
        if k < 2: x = torch.tanh(x)
    return x

def step(pose, vel, push, act):
    """One imagined step for every member. pose/vel (E,B,3), push/act (E,B,2)."""
    c, s = torch.cos(pose[..., 2]), torch.sin(pose[..., 2])
    def loc(vx, vy): return c * vx + s * vy, -s * vx + c * vy
    rx, ry = loc(push[..., 0] - pose[..., 0], push[..., 1] - pose[..., 1])
    ax, ay = loc(act[..., 0], act[..., 1])
    vx, vy = loc(vel[..., 0], vel[..., 1])
    x = torch.stack([rx * 5, ry * 5, ax / MAX_STEP, ay / MAX_STEP, vx * 4, vy * 4, vel[..., 2] * 0.5], -1)
    y = net(x)
    g = torch.sigmoid(y[..., 6])
    dlx, dly, dth = g * y[..., 0] * 0.02, g * y[..., 1] * 0.02, g * y[..., 2] * 0.1
    nvx, nvy, nw = y[..., 3] / 4, y[..., 4] / 4, y[..., 5] / 0.5
    pose = torch.stack([pose[..., 0] + c * dlx - s * dly, pose[..., 1] + s * dlx + c * dly, pose[..., 2] + dth], -1)
    vel = torch.stack([c * nvx - s * nvy, s * nvx + c * nvy, nw], -1)
    return pose, vel, y[..., 6]

def rollout(starts, n):
    idx = starts[..., None] + torch.arange(n, device=dev)  # (E,B,n)
    rows = D[idx]
    pose, vel = rows[:, :, 0, 0:3], rows[:, :, 0, 3:6]
    poses, logits = [], []
    for k in range(n):
        pose, vel, lg = step(pose, vel, rows[:, :, k, 6:8], rows[:, :, k, 8:10])
        poses.append(pose); logits.append(lg)
    return torch.stack(poses, 2), torch.stack(logits, 2), rows

def pose_err(pred, truth):
    d = torch.atan2(torch.sin(pred[..., 2] - truth[..., 2]), torch.cos(pred[..., 2] - truth[..., 2]))
    return torch.hypot(pred[..., 0] - truth[..., 0], pred[..., 1] - truth[..., 1]) + 0.1 * d.abs()

tr = torch.tensor(train_starts, device=dev)
te = torch.tensor(test_starts, device=dev)
t0 = time.time()
for it in range(args.steps):
    n = min(H, 2 + it * H // (args.steps // 3))  # curriculum: grow the open-loop length
    starts = tr[torch.randint(len(tr), (E, args.batch), device=dev)]
    pred, logit, rows = rollout(starts, n)
    truth = rows[:, :, :, 10:13]
    dpos = pred[..., :2] - truth[..., :2]
    dang = torch.atan2(torch.sin(pred[..., 2] - truth[..., 2]), torch.cos(pred[..., 2] - truth[..., 2]))
    loss = (dpos.pow(2).sum(-1) / 0.02 ** 2 + (dang / 0.2) ** 2).mean()
    moved = ((rows[:, :, :, 10:13] - rows[:, :, :, 0:3]).abs().sum(-1) > 1e-5).float()
    loss = loss + torch.nn.functional.binary_cross_entropy_with_logits(logit, moved)
    for g in opt.param_groups: g["lr"] = args.lr * (0.05 + 0.95 * 0.5 * (1 + np.cos(np.pi * it / args.steps)))
    opt.zero_grad(); loss.backward(); opt.step()
    if it % 1000 == 0:
        print(f"it {it} n {n} loss {loss.item():.4f} {time.time()-t0:.0f}s", flush=True)

with torch.no_grad():
    starts = te[torch.randint(len(te), (1, 4000), device=dev)].expand(E, -1)
    pred, _, rows = rollout(starts, H)
    err_member = pose_err(pred, rows[:, :, :, 10:13])
    mean_pose = pred.mean(0, keepdim=True)
    err_mean = pose_err(mean_pose, rows[:1, :, :, 10:13]).mean((0, 1)).cpu().numpy()
    start = rows[:1, :, :, 0:3][:, :, :1].expand(-1, -1, H, -1)
    err_static = pose_err(start, rows[:1, :, :, 10:13]).mean((0, 1)).cpu().numpy()
    print("DRIFT ensemble-mean pose error by step (1..20):", " ".join(f"{v:.4f}" for v in err_mean))
    print("DRIFT per-member mean:", " ".join(f"{v:.4f}" for v in err_member.mean((0, 1)).cpu().numpy()))
    print("DRIFT 'T never moves' baseline:", " ".join(f"{v:.4f}" for v in err_static))

with open(args.out, "wb") as f:
    f.write(struct.pack("<4i", E, len(sizes), 0, 0))
    f.write(struct.pack(f"<{len(sizes)}i", *sizes))
    for m in range(E):
        for w, b in params:
            f.write(w[m].T.contiguous().detach().cpu().numpy().astype("<f4").tobytes())  # (out,in) row-major
            f.write(b[m, 0].detach().cpu().numpy().astype("<f4").tobytes())
print("wrote", args.out)

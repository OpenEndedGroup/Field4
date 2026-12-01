"""Run faiss e-means in its own process: faiss and torch each ship an OpenMP runtime, and on macOS
loading both into one process aborts it.

    python -m novelty.emeans_worker in.npy k spherical(0|1) out.npz
"""

import sys

import numpy as np


def main():
    src, k, spherical, dst = sys.argv[1], int(sys.argv[2]), sys.argv[3] == "1", sys.argv[4]
    from faiss.contrib.e_means import NumpyEmeans
    X = np.ascontiguousarray(np.load(src), dtype=np.float32)
    em = NumpyEmeans(X.shape[1], k, spherical=spherical, seed=0)
    C, _ = em.train(X)
    _, labels = em.assign(X)
    np.savez(dst, centroids=np.asarray(C, np.float32), labels=np.asarray(labels).ravel().astype(np.int64))


if __name__ == "__main__":
    main()

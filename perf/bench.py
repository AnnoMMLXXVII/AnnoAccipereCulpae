#!/usr/bin/env python3
"""Latency benchmark for the expense API (standard library only).

Usage: python3 perf/bench.py [--base http://localhost:8080] [--rows 1000,5000]

Point it at a running API on an EMPTY database (it creates made-up rows).
It reports median/p95 latency for each CRUD call at each table size, plus the
size of GET /expense/ with and without gzip.
"""
import argparse, gzip, json, random, statistics, time, urllib.request

CATS = ["Grocery", "Food", "Gas", "Entertainment", "Technology", "Health", "Utility",
        "Rent", "Car", "Product", "Merchandise", "Subscription", "Loans", "Other", "Transport"]
SOURCES = ["Cash", "Chase", "Discover", "Citizens", "Fidelity"]
DESCS = [f"Store {i}" for i in range(400)]


def req(base, method, path, body=None, gz=False):
    data = None if body is None else json.dumps(body).encode()
    r = urllib.request.Request(base + path, data=data, method=method)
    if data is not None:
        r.add_header("Content-Type", "application/json")
    if gz:
        r.add_header("Accept-Encoding", "gzip")
    t = time.perf_counter()
    with urllib.request.urlopen(r) as resp:
        raw = resp.read()
        status = resp.status
        enc = resp.headers.get("Content-Encoding")
    ms = (time.perf_counter() - t) * 1000
    text = gzip.decompress(raw) if enc == "gzip" else raw
    return ms, status, (json.loads(text) if text else None), len(raw)


def row(rng, n):
    m, d = rng.randint(1, 12), rng.randint(1, 28)
    return {"date": f"{m:02d}/{d:02d}/2026", "description": f"{rng.choice(DESCS)} #{n}",
            "quantity": rng.randint(1, 4), "price": round(rng.uniform(1, 200), 2),
            "source": rng.choice(SOURCES), "category": rng.choice(CATS)}


def stats(xs):
    xs = sorted(xs)
    return f"median {statistics.median(xs):7.1f} ms   p95 {xs[int(len(xs) * 0.95) - 1]:7.1f} ms"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://localhost:8080")
    ap.add_argument("--rows", default="1000,5000")
    ap.add_argument("--repeat", type=int, default=30)
    a = ap.parse_args()
    rng = random.Random(42)
    count, n = 0, 0
    for target in [int(x) for x in a.rows.split(",")]:
        batch = []
        while count + len(batch) < target:
            n += 1
            batch.append(row(rng, n))
        print(f"\n=== table size {target} ===")
        if batch:
            for i in range(0, len(batch), 1000):
                chunk = batch[i:i + 1000]
                ms, st, _, _ = req(a.base, "PATCH", "/expense/", chunk)
                print(f"import {len(chunk):5d} new rows      {ms:8.1f} ms  ({st})")
            ms, st, _, _ = req(a.base, "PATCH", "/expense/", batch[-1000:])
            print(f"re-import 1000 dup rows   {ms:8.1f} ms  ({st})")
            count = target
        ms, _, rows, size = req(a.base, "GET", "/expense/")
        ms_gz, _, _, size_gz = req(a.base, "GET", "/expense/", gz=True)
        print(f"GET all ({len(rows)} rows)        {ms:8.1f} ms  {size / 1024:7.0f} KB   gzip: {ms_gz:7.1f} ms {size_gz / 1024:6.0f} KB")
        ids = [r["transactionId"] for r in rows]
        t_get, t_post, t_put, t_del, t_cat = [], [], [], [], []
        for i in range(a.repeat):
            t_get.append(req(a.base, "GET", f"/expense/{rng.choice(ids)}")[0])
            n += 1
            ms, _, created, _ = req(a.base, "POST", "/expense/", row(rng, n))
            t_post.append(ms)
            new_id = created[0]["transactionId"]
            edit = row(rng, n)
            t_put.append(req(a.base, "PUT", f"/expense/{new_id}", edit)[0])
            t_del.append(req(a.base, "DELETE", f"/expense/{new_id}")[0])
            t_cat.append(req(a.base, "GET", "/breakdowns/categories")[0])
        print(f"GET one                   {stats(t_get)}")
        print(f"POST one (create)         {stats(t_post)}")
        print(f"PUT one (edit)            {stats(t_put)}")
        print(f"DELETE one                {stats(t_del)}")
        print(f"GET breakdowns/categories {stats(t_cat)}")


if __name__ == "__main__":
    main()

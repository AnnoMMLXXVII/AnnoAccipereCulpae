# Performance results (2026-12-21)

Local PostgreSQL 16, API on the same machine, `perf/bench.py`, 30 repeats.
Every description is unique (worst case for the breakdown table). Times are
median ms unless noted. Remote databases add a network round trip per
statement, so the batching gains are larger there.

| Call | Before, 1k rows | After, 1k rows | Before, 5k rows | After, 5k rows |
| --- | --- | --- | --- | --- |
| Import 1,000 new rows (PATCH) | 3090* | 916* | 870–1240 | 235–256 |
| Re-import 1,000 duplicates | 553 | 136 | 237 | 45 |
| Create one (POST) | 14.1 | 10.5 | 20.5 | 10.7 |
| Edit one (PUT) | 20.1 | 12.3 | 26.4 | 12.1 |
| Delete one (DELETE) | 14.6 | 9.7 | 24.2 | 10.6 |
| Category breakdown (GET) | 7.6 | 5.2 | 13.8 | 5.0 |
| Grid load, gzip payload (GET all) | 156 KB | 22 KB | 786 KB | 109 KB |

\* first request after startup, includes JVM warm-up.

Before, single writes slowed down as data grew (20 to 26 ms at 5k), because
every write loaded the whole breakdown table. After, they stay flat at about 10 ms.

Run it yourself on an empty database:

```bash
DB_PASSWORD=... JPA_DDL_AUTO=create java -jar acceipere-culpae-api/target/*.jar &
python3 perf/bench.py --rows 1000,5000
```

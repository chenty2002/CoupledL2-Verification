# Message Generator parameter tuning

This project searches a finite parameter space for two Message Generators, two CoupledL2 caches, one HuanCun L3 cache, and backing RAM. It uses the search and result-classification code from [param_tuning](https://github.com/chenty2002/param_tuning). All source files and dependencies are ordinary files in the parent repository.

The directory contains runtime code, configuration, required support files, and license notices. Generated SystemVerilog, tool output, candidate results, and search summaries belong in ignored directories under `verilog/`.

## Files and tools

```text
XiangShan-CoupledL2-param-tuning/
├── search.json       # Parameter ranges and candidate budget
├── search.py         # Static constraints, ordered enumeration, and summaries
├── runner.py         # Generation, JasperGold execution, and independent recheck
├── provenance.py     # Source identity used when reading or resuming runs
├── formal/           # Runtime suite definitions, monitors, and bindings
├── Chisel/
│   ├── build.sc
│   ├── Makefile
│   ├── src/main/scala/messageGenerator/
│   ├── src/test/scala/coupledL2Verification/VerifyTop.scala
│   └── coupledL2/    # CoupledL2, HuanCun, Rocket Chip, utility, CDE, and HardFloat sources
└── verilog/          # Fixed verify.tcl and five support files
```

Running the full flow requires Python 3.9+, Git, `codex-run`, a JDK, Mill, JasperGold, and the Chisel 6 SystemVerilog generation tools. The runner uses `~/mill` through `codex-run`; `Chisel/.mill-version` selects Mill 0.11.5, and `build.sc` selects Scala 2.13.15 and Chisel 6.6.0. Python search code uses only the standard library. Dependencies are included locally; no submodule initialization or patch application is needed.

## Entry points

From this directory:

```bash
python3 search.py list --limit 20
python3 search.py prepare
python3 search.py summary
python3 runner.py
python3 runner.py --recheck
python3 runner.py --search
```

`list` shows candidates in order. `prepare` writes the next candidate description, and `summary` reads saved results. The default runner processes one candidate. `--search` continues through ordered candidates, independently rechecks the first feasible candidate, and stops at a minimum, an exhausted space, a candidate limit, or an unresolved result.

Both scripts accept `--config` and `--runs`. The default output location is `verilog/runs-row-probe/<candidate-id>/`. Use `--runs PATH` to choose a different output directory. Run only one runner at a time to avoid shared Mill and JasperGold state conflicts.

The runner invokes `coupledL2Verification.ParamVerifyTop` with all 16 parameters as `key=value` arguments and an output path. From this directory, `make -C Chisel verify` processes one ordered candidate, and `make -C Chisel auto` runs the ordered search with recheck. The root repository's indexed `make verify` flow is separate from this search.

## Parameters and ordering

`search.json` is the sole search-space configuration. It accepts 16 known parameter keys and integer ranges defined by `min + n*step <= max`. Missing keys use `search.py` baseline values. The default configuration lists set counts in steps of two, and the static filter keeps powers of two. `search.max_candidates=0` removes the candidate limit. A nonzero limit counts statically eligible candidates, excluding bulk static pruning.

| Keys | Meaning |
| --- | --- |
| `l1.ways`, `l1.sets` | Directory ways and sets in each Message Generator |
| `l1.mshrs` | Ordinary transaction entries and source IDs in each Message Generator |
| `l2.ways`, `l2.sets`, `l2.mshrs` | Geometry and ordinary MSHRs in each CoupledL2 |
| `l3.ways`, `l3.sets`, `l3.mshrs` | Geometry and ordinary MSHRs in HuanCun L3 |
| `l1/l2/l3.blockBytes` | Fixed at 2 |
| `l1/l2/l3.channelBytes` | Fixed at 1 |
| `ram.width` | RAM address width, from 5 through 32 bits |

The `l1.*` field names also identify Message Generator checks in the property manifest. Each generator enables `retainedGrantCopy` and has exactly `l1.mshrs` ordinary entries, with source IDs in `[0, l1.mshrs)`. Its request inputs select valid, address, Acquire or Release, permission, store enable, and a 16-bit data value. Stores follow the generator's permission and conflict rules. Input addresses are not restricted to zero.

Candidates are ordered lexicographically by:

1. Total directory data capacity: `2*l1.ways*l1.sets*l1.blockBytes + 2*l2.ways*l2.sets*l2.blockBytes + l3.ways*l3.sets*l3.blockBytes`.
2. Total transaction/MSHR entries: `2*l1.mshrs + 2*l2.mshrs + l3.mshrs`.
3. The sum of the three `channelBytes` values.
4. The complete parameter tuple in sorted key order.

The capacity score counts Message Generator directory data and cache data; it does not estimate all implementation storage. Search does not assume that feasibility is monotonic in any parameter.

Static constraints require at least two ways and two transaction or MSHR entries per layer, with power-of-two set counts of at least two. The RAM address width is between 5 and 32 bits, and every layer must satisfy `4*sets <= 2**ram.width` so RAM can address two blocks per set. L3 must have at least as many sets as L2. Each Message Generator supports up to 16 transaction entries. The ranges in `search.json` define the candidate domain before these checks.

The isolated row-probe cover uses byte addresses 0 and 4. With two-byte blocks, the set index is `(address // 2) % sets`. The two blocks must share a Message Generator set and occupy distinct L2 sets. Python filters candidates by this relation, and Scala checks it again at generation. JasperGold must still find the actual directory writes, residency, Probe, and matching final ProbeAck beat. RAM uses one-byte beats and `TLFragmenter(1, 2)`.

The search filters per-parameter values and partitions valid domains by RAM width and L2 sets before merging ordered candidate streams. `rank` counts statically eligible candidates; `total` counts the original space, `eligible_total` counts eligible candidates, and `counts.static_reject` counts bulk pruning. `attempted` counts eligible candidates with saved results. `prepare` stores pruning information and candidate descriptions without creating a directory for every invalid combination. Existing outputs are preserved.

## Parameter checks

Parameter assertions are enabled once reset has been sampled on a clock edge. `formal/manifest.py` expands the expected properties for each candidate. JasperGold evaluates the core properties and eight workload and protocol suites in separate environments. [Workload property list](formal/properties.json)

The core checks observe directory rows, address decoding, slot allocation and retirement, backpressure, and TileLink transfers. The `l1` checks observe the Message Generator. Its Acquire slot checks track the request from allocation through retirement. Its backpressure check covers shared Acquire and Release capacity. The link checks match each accepted Acquire to its Grant or both GrantData beats by source ID, size, and sink as applicable. The two L2 covers still require actual directory misses that allocate an MSHR. A shared L3 cover tracks contention and a matching Probe during the lifetime of one occupied slot.

The workload monitors check cold service, bus contention, crossed refill delivery, refill restart, a private working set, hot-line retention under interference, and the isolated row probe. Generator-side bindings observe real slot allocations, directory writes, and A/D handshakes exported by the Chisel top. Cold, private-working-set, and interference profiles include generator input validity and drive requests without stores. Crossed refill coverage uses the adapted model's unconstrained request inputs.

The runner can screen some small-entry candidates with a required service assertion before running the complete suite. An early rejection needs a processed counterexample and its waveform. With wider addresses, screening can restrict accesses to the low 32 bytes. Above 12 bits, the script checks the generated RAM equations and verifies that the low-address RAM model is bound to the physical instance. Feasibility requires the full suite on the full RTL.

## Results and recheck

Candidate statuses are `static_reject`, `compile_failed`, `cex`, `tool_failed`, `property_missing`, `unknown`, `feasible_proved`, and `bounded_no_cex`. Static rejection, compilation failure, and counterexamples reject a candidate. Tool failure, missing properties, and unknown results stop ordered search at that candidate.

A feasible result requires successful generation, complete assertion and cover lists, processed statuses, and a waveform for every required cover. `feasible_proved` requires all selected assertions to be proved. `bounded_no_cex` permits supported unresolved assertion statuses only when their suite reaches its configured proof limit. A counterexample must come from a required assertion and have a recorded waveform. A candidate-dependent elaboration failure rejects the candidate. Other build or tool failures stop the search.

The core suite has a 180-second proof limit. The other suites have limits between 25 and 60 seconds, and the bus suite can retry an unresolved burst cover for another 30 seconds. The runner allows 900 seconds for generation and 2100 seconds for the complete JasperGold invocation. [Suite configuration](formal/verify.py)

Each suite records its log, property statuses, and waveforms in the candidate directory. The runner records the candidate and source and tool information in `result.json`. `--search` updates `search_summary.json` in the selected runs directory.

The runner records the generation inputs before emitting RTL. `--resume-generated` continues a candidate whose JasperGold run has yet to start. `--finalize-existing` classifies a completed run. Both require the saved candidate, source state, verification scripts, support files, and generated RTL to match the current inputs.

The first feasible candidate enters `pending_recheck`. `--recheck` regenerates and reruns it in a fresh sibling directory. The runner reports `minimum` after a feasible recheck with matching inputs and generated RTL. This result is relative to the configured search space, ordering, properties, and proof budgets. All tracked files in the tuning directory support execution or documentation. Run outputs are ignored.

## Licenses

License notices remain next to the corresponding source directories. Mulan PSL v2 notices retain the supplied Chinese and English license text.

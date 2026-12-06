# Message Generator parameter tuning

This project searches a finite parameter space for two Message Generators, two CoupledL2 caches, one HuanCun L3 cache, and backing RAM. It uses the search and result-classification code from [param_tuning](https://github.com/chenty2002/param_tuning). All source files and dependencies are ordinary files in the parent repository.

The directory contains runtime code, configuration, required support files, and license notices. Generated SystemVerilog, tool output, candidate results, and search summaries belong in ignored directories under `verilog/`.

## Files and tools

```text
XiangShan-CoupledL2-Param-Tuning/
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

Both scripts accept `--config` and `--runs`. The default output location is `verilog/runs-generator/<candidate-id>/`. Use `--runs PATH` to choose a different output directory. Run only one runner at a time to avoid shared Mill and JasperGold state conflicts.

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

The `l1.*` configuration fields describe the Message Generators, whose core property labels use the `__generator_*` suffix. Each generator enables `retainedGrantCopy` and has exactly `l1.mshrs` ordinary entries, with source IDs in `[0, l1.mshrs)`. Its request inputs select valid, address, Acquire or Release, permission, store enable, and a 16-bit data value. Stores follow the generator's permission and conflict rules. Input addresses are not restricted to zero.

Candidates are ordered lexicographically by:

1. Total directory data capacity: `2*l1.ways*l1.sets*l1.blockBytes + 2*l2.ways*l2.sets*l2.blockBytes + l3.ways*l3.sets*l3.blockBytes`.
2. Total transaction/MSHR entries: `2*l1.mshrs + 2*l2.mshrs + l3.mshrs`.
3. The sum of the three `channelBytes` values.
4. The complete parameter tuple in sorted key order.

The capacity score counts Message Generator directory data and cache data; it does not estimate all implementation storage. Search does not assume that feasibility is monotonic in any parameter.

Static checks require at least two ways, power-of-two set counts, and at least as many L3 sets as L2 sets. The row probe needs distinct L2 sets for blocks at byte addresses 0 and 4, so L2 must have at least four sets. The two blocks can occupy distinct physical Message Generator directory rows in the same set or in different sets.

The burst cover needs at least three Acquire source IDs per Message Generator and L2 link. L3 still requires at least two ordinary MSHRs. Each Message Generator supports up to 16 entries. RAM address width must be between 5 and 32 bits, and each layer must satisfy `4*sets <= 2**ram.width` so RAM can address two blocks per set. RAM uses one-byte beats and `TLFragmenter(1, 2)`. The ranges in `search.json` define the candidate domain before these checks.

The search filters per-parameter values and partitions valid domains by RAM width and L2 sets before merging ordered candidate streams. `rank` counts statically eligible candidates; `total` counts the original space, `eligible_total` counts eligible candidates, and `counts.static_reject` counts bulk pruning. `attempted` counts eligible candidates with saved results. `prepare` stores pruning information and candidate descriptions without creating a directory for every invalid combination. Existing outputs are preserved.

## Parameter checks

Parameter assertions are enabled once reset has been sampled on a clock edge. JasperGold evaluates each suite in a separate environment. [Bound property list](formal/properties.json) · [Core property expansion](formal/manifest.py)

| Suite | Checks | Proof limit |
| --- | --- | ---: |
| `core` | Message Generator Acquire slot allocation and retirement, backpressure, and A-channel stability. L2 and L3 directory and transaction checks, with L2 miss allocation covers, L3 contention and assembly checks, and RAM readback | 180 s |
| `eligible` | Refill service readiness when an eligible request follows a consumed line | 60 s |
| `rows` | Writes of blocks 0 and 4 into distinct Message Generator directory rows and distinct L2 sets, with both blocks resident in L2 before a Probe and its matching final ProbeAck beat | 60 s |
| `burst` | On each of the two Message Generator links and two L2 links, three Acquires on distinct blocks and source IDs before a Grant, followed by a matching Grant. All four link observations must occur in one trace | 60 s |

Message Generator retirement follows the slot's actual transition to idle. The row observer reports the physical directory entry selected by the commit logic. L2 MSHR uniqueness applies within each request channel, allowing separate Acquire and Probe slots to track the same block.

For candidates with up to four L3 MSHRs, the runner can screen the required refill-readiness assertion before evaluating the complete set. Early rejection requires a processed counterexample and its waveform. For wider addresses, screening can limit accesses to the low 32 bytes. Above 12 bits, the script checks the generated RAM equations and confirms that the low-address RAM model is bound to the physical instance. Feasibility requires the full suites on the full RTL.

## Results and recheck

Candidate statuses are `static_reject`, `compile_failed`, `cex`, `tool_failed`, `property_missing`, `unknown`, `feasible_proved`, and `bounded_no_cex`. Static rejection, compilation failure, and counterexamples reject a candidate. Tool failure, missing properties, and unknown results stop ordered search at that candidate.

A feasible result requires successful generation, complete assertion and cover lists, processed statuses, and a waveform for every required cover. `feasible_proved` requires all selected assertions to be proved. `bounded_no_cex` permits supported unresolved assertion statuses only when their suite reaches its configured proof limit. A counterexample must come from a required assertion and have a recorded waveform. A candidate-dependent elaboration failure rejects the candidate. Other build or tool failures stop the search.

The runner allows 900 seconds for generation and 2100 seconds for the complete JasperGold invocation. [Suite configuration](formal/verify.py)

Each suite records its log, property statuses, and waveforms in the candidate directory. The runner records the candidate and source and tool information in `result.json`. `--search` updates `search_summary.json` in the selected runs directory.

The runner records the generation inputs before emitting RTL. `--resume-generated` continues a candidate whose JasperGold run has yet to start. `--finalize-existing` classifies a completed run. Both require the saved candidate, source state, verification scripts, support files, and generated RTL to match the current inputs.

The first feasible candidate enters `pending_recheck`. `--recheck` regenerates and reruns it in a fresh sibling directory. The runner reports `minimum` after a feasible recheck with matching inputs and generated RTL. This result is relative to the configured search space, ordering, properties, and proof budgets. All tracked files in the tuning directory support execution or documentation. Run outputs are ignored.

## Licenses

License notices remain next to the corresponding source directories. Mulan PSL v2 notices retain the supplied Chinese and English license text.

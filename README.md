# CoupledL2 Message Generator

This repository verifies two CoupledL2 instances, a HuanCun L3 cache, and backing memory. Most cases use Message Generator clients at the TileLink boundary. The original progress case P1 uses CoupledL2AsL1. Each verification project includes its cache implementation, observation modules, and assertions so that behavior can be examined across implementation variants.

```text
Message Generator 0 -> CoupledL2 0 --\
                                      TLXbar -> HuanCun L3 -> TLRAM
Message Generator 1 -> CoupledL2 1 --/
```

## Repository structure

Each property has a numbered project under `code/`.

```text
code/
├── XiangShan-CoupledL2-Progress/       P1–P5
├── XiangShan-CoupledL2-Consistency/    D1–D2
├── XiangShan-CoupledL2-Legality/       Q1–Q5
├── XiangShan-CoupledL2-Param-Tuning/
├── XiangShan-CoupledL2-Native-L1/
├── XiangShan-CoupledL2-TL-Test/
└── preprocess_sva.py
```

| Project | Check or observed scenario | Waveform | Cycles |
|---|---|---|---:|
| [P1](code/XiangShan-CoupledL2-Progress/P1/Chisel/README.md) | Bounded progress with CoupledL2AsL1 | [P1.fst](code/XiangShan-CoupledL2-Progress/P1/P1.fst) | 1,011 |
| [P2](code/XiangShan-CoupledL2-Progress/P2/Chisel/README.md) | Single-way replacement wait | [P2.fst](code/XiangShan-CoupledL2-Progress/P2/P2.fst) | 1,498 |
| [P3](code/XiangShan-CoupledL2-Progress/P3/Chisel/README.md) | Two-way replacement wait | [P3.fst](code/XiangShan-CoupledL2-Progress/P3/P3.fst) | 4,432 |
| [P4](code/XiangShan-CoupledL2-Progress/P4/Chisel/README.md) | Two-way replacement wait | [P4.fst](code/XiangShan-CoupledL2-Progress/P4/P4.fst) | 10,121 |
| [P5](code/XiangShan-CoupledL2-Progress/P5/Chisel/README.md) | 200-cycle response bound | [P5.fst](code/XiangShan-CoupledL2-Progress/P5/P5.fst) | 208 |
| [D1](code/XiangShan-CoupledL2-Consistency/D1/Chisel/README.md) | Write and read back | [D1.fst](code/XiangShan-CoupledL2-Consistency/D1/D1.fst) | 261 |
| [D2](code/XiangShan-CoupledL2-Consistency/D2/Chisel/README.md) | Shared-copy equality | [D2.fst](code/XiangShan-CoupledL2-Consistency/D2/D2.fst) | 39,946 |
| [Q1](code/XiangShan-CoupledL2-Legality/Q1/Chisel/README.md) | Peer L2 Tip / Branch | [Q1.fst](code/XiangShan-CoupledL2-Legality/Q1/Q1.fst) | 15,083 |
| [Q2](code/XiangShan-CoupledL2-Legality/Q2/Chisel/README.md) | L2/L3 Trunk / Tip | [Q2.fst](code/XiangShan-CoupledL2-Legality/Q2/Q2.fst) | 18,920 |
| [Q3](code/XiangShan-CoupledL2-Legality/Q3/Chisel/README.md) | L2/L3 Trunk / Branch | [Q3.fst](code/XiangShan-CoupledL2-Legality/Q3/Q3.fst) | 37,240 |
| [Q4](code/XiangShan-CoupledL2-Legality/Q4/Chisel/README.md) | L2/L3 Tip / Tip | [Q4.fst](code/XiangShan-CoupledL2-Legality/Q4/Q4.fst) | 19,447 |
| [Q5](code/XiangShan-CoupledL2-Legality/Q5/Chisel/README.md) | L2/L3 Tip / Branch | [Q5.fst](code/XiangShan-CoupledL2-Legality/Q5/Q5.fst) | 9,537 |

Miss status holding registers (MSHRs) track outstanding cache requests. Bounded progress assertions detect requests that exceed a configured cycle limit. A failure still requires analysis of the wait dependencies to determine whether it is a deadlock.

`XiangShan-CoupledL2-Native-L1` provides the Native L1 comparison flow. `XiangShan-CoupledL2-TL-Test` provides the TL-Test simulation baseline.

The verification projects contain:

- `Chisel/src/main/scala/messageGenerator/`: `TLMessageGenerator.scala` and the C-channel sender, `MsgGenSourceC.scala`.
- `Chisel/src/test/scala/`: verification tops, generation entry points, and regression sources.
- `Chisel/set_verify.py`: SystemVerilog post-processing that retains formal checks, Message Generator self-checks, and progress-timer assertions where applicable. D1 retains the two client consistency checks.
- `Verilog/`: JasperGold launch scripts and black-box support files. Generated tops use the property ID in the filename. D1 and Q2–Q5 include the generated tops.
- Each numbered project stores its `.fst` waveform next to `cause.txt`. Scenario figures are stored in the repository-level `figures/` directory.
- `rocket-chip/`, `utility/`, and `HuanCun/`: dependencies used by the caches and message generators. Some projects place these dependencies under `Chisel/coupledL2/`.

## Message Generator

The verification tops instantiate `TLMessageGenerator` directly. The generator tracks cache-line addresses, permissions, data, outstanding acquisitions, Grant/GrantAck responses, probes, and Release/ReleaseAck exchanges. It also handles multibeat transfers and channel handshakes.

Top-level inputs select the request address, Acquire or Release operation, exclusive-permission request, and store data. Stores take effect only when the generator holds the required permission. In `P2` through `P4`, valid inputs update a request-address register. Other projects use the address input directly. The generator's `in_valid` is tied high in the indexed verification tops. The parameter tuning top exposes valid as an input.

The small profile typically uses 2-byte cache lines, 1-byte channel beats, four source IDs, and three ordinary transaction entries. Some projects enable `retainedGrantCopy`; its setting is defined in the corresponding `VerifyTop.scala`. Observation modules compare state and data exposed by the implementation. These checks do not establish coverage of all processor behaviors.

## Requirements and quick start

The main flow requires Java, Mill, Python 3, and JasperGold (`jg`). Generation scripts invoke `python`, which must resolve to Python 3. Tool versions are specified in each project's `.mill-version` and `build.sc`. The `D2` and `D1` projects use Chisel 6.6.0; the other indexed Message Generator projects use Chisel 3.6. The parameter tuning project also uses Chisel 6.6.0. Chisel 6 SystemVerilog generation also requires `firtool`.

To check the archived D1 top from the repository root, run

```bash
(cd code/XiangShan-CoupledL2-Consistency/D1/Verilog && jg -no_gui -tcl D1.tcl)
```

D1 uses the small Message Generator profile with the SRAM mapping fix and
without the historical L2 GrantData patch. Client 1 (`VerifyTop._GEN_1`)
read stale data after an L3 refill. The archived run took 490.2 s of wall time
and produced a 261-cycle trace. See the [D1 notes](code/XiangShan-CoupledL2-Consistency/D1/Chisel/README.md).

The following commands regenerate the selected top and can overwrite the archived RTL.
Run them from the repository root.

```bash
make help
make verify D2
make verify IDX=D1
make verify D1 VERIFY_MODE=large
make verify P5 VERIFY_MODE=large
```

`VERIFY_MODE` defaults to `small`. P1–P5, D1–D2 and Q1 also support `large`. The root entry point generates the selected top. P1–P5, D1–D2 and Q1 use `Verilog/setup.sh`. Q2–Q5 run JasperGold with their own `Verilog/verify.tcl`.

To generate a top directly from a project's `Chisel/` directory:

```bash
# D2 and D1
make auto

# P1 through P5 and Q1 through Q5
make auto-l2l3l2
```

Then enter that project's `Verilog/` directory and use its generated filename:

```bash
./setup.sh VerifyTop_D2.sv
# Optional arguments: proof time limit in hours, threads, maximum jobs per engine
./setup.sh VerifyTop_D2.sv 24 16 32
```

When invoking a top through Mill directly, set `VERIFY_MODE=small` or `VERIFY_MODE=large`. The local Makefiles supply the `small` default.

Q2–Q5 support only the small profile. Use `make verify Q2` or run `jg -no_gui -tcl verify.tcl` in the corresponding Verilog directory. TL-Test supports P1–P5, D1–D2 and Q1.

## P1 with CoupledL2AsL1

Run `make verify P1 VERIFY_MODE=small` from the repository root. The verification top defaults to `CoupledL2AsL1` for this case. The [archived waveform](code/XiangShan-CoupledL2-Progress/P1/P1.fst) records the original 1,011-cycle counterexample for the 1,000-cycle progress bound. See the [case notes](code/XiangShan-CoupledL2-Progress/P1/cause.txt) for the probe-starvation sequence.

## Parameter profiles and progress-check ablation

Each project's `VerifyTop.scala` defines the generator sets and ways, cache-line and channel widths, transaction-entry counts, L2/L3 parameters, and memory address range. Parameter values differ across implementation variants; use the configuration in the selected project.

For `P1` through `P4`, the `timers_N` bounded assertions can be converted to unbounded SystemVerilog Assertions (SVA) eventuality checks:

```bash
make verify P1 VERIFY_ABLATION=wo-bounded-liveness
python code/preprocess_sva.py --case P1 --dry-run
```

`P5` uses `assertLivenessTimer` and is not supported by this conversion entry point. `VERIFY_ABLATION` defaults to `none`. Check the generated assertions and tool results to determine which properties are active and what has been verified; source-level wiring alone is not a completed verification result.

## Parameter tuning

[`code/XiangShan-CoupledL2-Param-Tuning/`](code/XiangShan-CoupledL2-Param-Tuning/README.md) provides ordered parameter search for two Message Generators, two CoupledL2 caches, HuanCun L3, and RAM. Its search and result-classification code comes from [param_tuning](https://github.com/chenty2002/param_tuning). Sources and dependencies are ordinary files in this repository.

The `l1.*` configuration fields describe Message Generator directory geometry and transaction entries. The runner checks core properties, refill readiness, directory placement and ProbeAck, and three-request bursts on all four client and L2 links. A feasible candidate needs a waveform for every required cover and an independent recheck before the search reports a minimum. Runtime output and experiment results are ignored.

Run this separate flow from its own directory:

```bash
cd code/XiangShan-CoupledL2-Param-Tuning
python3 search.py list --limit 20
python3 runner.py --search
```

See its [README](code/XiangShan-CoupledL2-Param-Tuning/README.md) for tool requirements, parameter meanings, and result rules. It uses `Chisel/` for the source project and `verilog/` for fixed support files and ignored runtime output.

## Native L1 and TL-Test

Native L1 and TL-Test have separate sources, build files, and entry points:

```bash
make native-l1
make native-l1-help
make tltest P1
make tltest all
make tltest-help
```

Native L1 uses the client in `Chisel/src/main/scala/nativeL1/`. Its `Chisel/Makefile` target `auto` generates `VerifyTop_all.sv`, which is passed to `Verilog/setup.sh`. Set `NATIVE_L1_TOP` to override the top-file path. TL-Test dependencies and options are described in its [README](code/XiangShan-CoupledL2-TL-Test/README.md). The simulation flow also requires Verilator, CMake, a C++ compiler, and the SQLite development library.

## Waveforms

The table above links each case to its trace. P1 uses CoupledL2AsL1.
The other eleven cases use the small Message Generator profile.
Q2–Q5 contain selected JasperGold signals and recovered inputs through
the failure cycle. Their monitors track directory writes for block 0.
Q2–Q4 came from grouped searches and Q5 from a single check.
The packaged tops each check one member. New searches can produce
different traces and timings.

Q1–Q5 show a same-block ProbeAck sent before ReleaseAck. These traces
do not establish a cache defect under a compliant client. The project
notes describe the sequence and the scope of each waveform.

## Scenario figures

- [Probe-blocking scenario](figures/P1.png)
- [Same-set replacement and Probe wait](figures/P2.png)
- [Same-set contention](figures/P3.png)
- [TileLink state scenario](figures/Q1.png)
- [Data consistency scenario](figures/D1.png)
- [Shared-copy data scenario](figures/D2.png)

## License notices

Source and dependency licenses are provided in their respective directories. Mulan PSL v2 [license files](code/XiangShan-CoupledL2-Progress/P5/Chisel/LICENSE) retain the Chinese and English license text supplied with the sources.

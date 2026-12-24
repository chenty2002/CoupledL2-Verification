# CoupledL2 Message Generator

This repository verifies two CoupledL2 instances, a HuanCun L3 cache, and backing memory. Most cases use Message Generator clients at the TileLink boundary. Each verification project includes its cache implementation, observation modules, and assertions so that behavior can be examined across implementation variants.

```text
Message Generator 0 -> CoupledL2 0 --\
                                      TLXbar -> HuanCun L3 -> TLRAM
Message Generator 1 -> CoupledL2 1 --/
```

## Repository structure

Each property has a project directory under `code/`.

```text
code/
├── XiangShan-CoupledL2-Progress/       deadlock_v0–deadlock_v4
├── XiangShan-CoupledL2-Consistency/    write_read–copy_equality
├── XiangShan-CoupledL2-Legality/       peer_l2_TT-B–l2l3_TT_B
├── XiangShan-CoupledL2-Param-Tuning/
├── XiangShan-CoupledL2-Native-L1/
├── XiangShan-CoupledL2-TL-Test/
└── preprocess_sva.py
```

| Project | Check or observed scenario | Waveform | Cycles |
|---|---|---|---:|
| [deadlock_v0](code/XiangShan-CoupledL2-Progress/deadlock_v0/Chisel/README.md) | Hint traffic starves Probe | [deadlock_v0.fst](code/XiangShan-CoupledL2-Progress/deadlock_v0/deadlock_v0.fst) | 1,008 |
| [deadlock_v1](code/XiangShan-CoupledL2-Progress/deadlock_v1/Chisel/README.md) | Single-way replacement wait | [deadlock_v1.fst](code/XiangShan-CoupledL2-Progress/deadlock_v1/deadlock_v1.fst) | 1,498 |
| [deadlock_v2](code/XiangShan-CoupledL2-Progress/deadlock_v2/Chisel/README.md) | Two-way replacement wait | [deadlock_v2.fst](code/XiangShan-CoupledL2-Progress/deadlock_v2/deadlock_v2.fst) | 4,432 |
| [deadlock_v3](code/XiangShan-CoupledL2-Progress/deadlock_v3/Chisel/README.md) | Two-way replacement wait | [deadlock_v3.fst](code/XiangShan-CoupledL2-Progress/deadlock_v3/deadlock_v3.fst) | 10,121 |
| [deadlock_v4](code/XiangShan-CoupledL2-Progress/deadlock_v4/Chisel/README.md) | 200-cycle response bound | [deadlock_v4.fst](code/XiangShan-CoupledL2-Progress/deadlock_v4/deadlock_v4.fst) | 208 |
| [write_read](code/XiangShan-CoupledL2-Consistency/write_read/Chisel/README.md) | Write and read back | [write_read.fst](code/XiangShan-CoupledL2-Consistency/write_read/write_read.fst) | 261 |
| [copy_equality](code/XiangShan-CoupledL2-Consistency/copy_equality/Chisel/README.md) | Shared-copy equality | [copy_equality.fst](code/XiangShan-CoupledL2-Consistency/copy_equality/copy_equality.fst) | 39,946 |
| [peer_l2_TT-B](code/XiangShan-CoupledL2-Legality/peer_l2_TT-B/Chisel/README.md) | Peer L2 Tip / Branch | [peer_l2_TT-B.fst](code/XiangShan-CoupledL2-Legality/peer_l2_TT-B/peer_l2_TT-B.fst) | 15,083 |
| [l2l3_T_TT](code/XiangShan-CoupledL2-Legality/l2l3_T_TT/Chisel/README.md) | L2/L3 Trunk / Tip | [l2l3_T_TT.fst](code/XiangShan-CoupledL2-Legality/l2l3_T_TT/l2l3_T_TT.fst) | 18,920 |
| [l2l3_T_B](code/XiangShan-CoupledL2-Legality/l2l3_T_B/Chisel/README.md) | L2/L3 Trunk / Branch | [l2l3_T_B.fst](code/XiangShan-CoupledL2-Legality/l2l3_T_B/l2l3_T_B.fst) | 37,240 |
| [l2l3_TT_TT](code/XiangShan-CoupledL2-Legality/l2l3_TT_TT/Chisel/README.md) | L2/L3 Tip / Tip | [l2l3_TT_TT.fst](code/XiangShan-CoupledL2-Legality/l2l3_TT_TT/l2l3_TT_TT.fst) | 19,447 |
| [l2l3_TT_B](code/XiangShan-CoupledL2-Legality/l2l3_TT_B/Chisel/README.md) | L2/L3 Tip / Branch | [l2l3_TT_B.fst](code/XiangShan-CoupledL2-Legality/l2l3_TT_B/l2l3_TT_B.fst) | 9,537 |

Miss status holding registers (MSHRs) track outstanding cache requests. Bounded progress assertions detect requests that exceed a configured cycle limit. A failure still requires analysis of the wait dependencies to determine whether it is a deadlock.

`XiangShan-CoupledL2-Native-L1` provides the Native L1 comparison flow. `XiangShan-CoupledL2-TL-Test` provides the TL-Test simulation baseline.

The verification projects contain:

- `Chisel/src/main/scala/messageGenerator/`: `TLMessageGenerator.scala` and the C-channel sender, `MsgGenSourceC.scala`.
- `Chisel/src/test/scala/`: verification tops, generation entry points, and regression sources.
- `Chisel/set_verify.py`: SystemVerilog post-processing that retains formal checks, Message Generator self-checks, and progress-timer assertions where applicable. write_read retains the two client consistency checks.
- `Verilog/`: JasperGold launch scripts and black-box support files. Generated tops use the property ID in the filename. write_read and l2l3_T_TT–l2l3_TT_B include the generated tops.
- Each case directory stores its `.fst` waveform next to `cause.txt`. Scenario figures are stored in the repository-level `figures/` directory.
- `rocket-chip/`, `utility/`, and `HuanCun/`: dependencies used by the caches and message generators. Some projects place these dependencies under `Chisel/coupledL2/`.

## Message Generator

The verification tops instantiate `TLMessageGenerator` directly. The generator tracks cache-line addresses, permissions, data, outstanding acquisitions, Grant/GrantAck responses, probes, and Release/ReleaseAck exchanges. It also handles multibeat transfers and channel handshakes.

Top-level inputs select the request address, Acquire or Release operation, exclusive-permission request, and store data. Stores take effect only when the generator holds the required permission. In `deadlock_v0`, the generator reuses the Release-with-store input combination as a legal Hint request with `PREFETCH_READ`. In `deadlock_v1` through `deadlock_v3`, valid inputs update a request-address register. Other projects use the address input directly. The generator's `in_valid` is tied high in the indexed verification tops. The parameter tuning top exposes valid as an input.

The small profile typically uses 2-byte cache lines, 1-byte channel beats, four source IDs, and three ordinary transaction entries. Some projects enable `retainedGrantCopy`; its setting is defined in the corresponding `VerifyTop.scala`. Observation modules compare state and data exposed by the implementation. These checks do not establish coverage of all processor behaviors.

## Requirements and quick start

The main flow requires Java, Mill, Python 3, and JasperGold (`jg`). Generation scripts invoke `python`, which must resolve to Python 3. Tool versions are specified in each project's `.mill-version` and `build.sc`. The `copy_equality` and `write_read` projects use Chisel 6.6.0; the other indexed Message Generator projects use Chisel 3.6. The parameter tuning project also uses Chisel 6.6.0. Chisel 6 SystemVerilog generation also requires `firtool`.

To check the archived write_read top from the repository root, run

```bash
(cd code/XiangShan-CoupledL2-Consistency/write_read/Verilog && jg -no_gui -tcl write_read.tcl)
```

write_read uses the small Message Generator profile with the SRAM mapping fix and
without the historical L2 GrantData patch. Client 1 (`VerifyTop._GEN_1`)
read stale data after an L3 refill. The archived run took 490.2 s of wall time
and produced a 261-cycle trace. See the [write_read notes](code/XiangShan-CoupledL2-Consistency/write_read/Chisel/README.md).

The following commands regenerate the selected top and can overwrite the archived RTL.
Run them from the repository root.

```bash
make help
make verify copy_equality
make verify IDX=write_read
make verify write_read VERIFY_MODE=large
make verify deadlock_v4 VERIFY_MODE=large
```

`VERIFY_MODE` defaults to `small`. deadlock_v0 through deadlock_v4, write_read, copy_equality and peer_l2_TT-B also support `large`. The root entry point generates the selected top. deadlock_v0 through deadlock_v4, write_read, copy_equality and peer_l2_TT-B use `Verilog/setup.sh`. l2l3_T_TT, l2l3_T_B, l2l3_TT_TT and l2l3_TT_B run JasperGold with their own `Verilog/verify.tcl`.

To generate a top directly from a project's `Chisel/` directory:

```bash
# copy_equality and write_read
make auto

# deadlock_v0 through deadlock_v4 and peer_l2_TT-B through l2l3_TT_B
make auto-l2l3l2
```

Then enter that project's `Verilog/` directory and use its generated filename:

```bash
./setup.sh VerifyTop_copy_equality.sv
# Optional arguments: proof time limit in hours, threads, maximum jobs per engine
./setup.sh VerifyTop_copy_equality.sv 24 16 32
```

When invoking a top through Mill directly, set `VERIFY_MODE=small` or `VERIFY_MODE=large`. The local Makefiles supply the `small` default.

l2l3_T_TT, l2l3_T_B, l2l3_TT_TT and l2l3_TT_B support only the small profile. Use `make verify l2l3_T_TT` or run `jg -no_gui -tcl verify.tcl` in the corresponding Verilog directory. TL-Test supports deadlock_v0 through deadlock_v4, write_read, copy_equality and peer_l2_TT-B.

## deadlock_v0 with Message Generator

Run `make verify deadlock_v0 VERIFY_MODE=small` from the repository root. The verification top defaults to `VERIFY_INPUT_MODE=message_generator`. The [archived waveform](code/XiangShan-CoupledL2-Progress/deadlock_v0/deadlock_v0.fst) records the 1,008-cycle counterexample for the 1,000-cycle progress bound, where repeated legal Hint requests keep an L3 Probe from entering the L2 RequestArb. See the [case notes](code/XiangShan-CoupledL2-Progress/deadlock_v0/cause.txt) for the Hint-starvation sequence.

## Parameter profiles and progress-check ablation

Each project's `VerifyTop.scala` defines the generator sets and ways, cache-line and channel widths, transaction-entry counts, L2/L3 parameters, and memory address range. Parameter values differ across implementation variants; use the configuration in the selected project.

For `deadlock_v0` through `deadlock_v3`, the `timers_N` bounded assertions can be converted to unbounded SystemVerilog Assertions (SVA) eventuality checks:

```bash
make verify deadlock_v0 VERIFY_ABLATION=wo-bounded-liveness
python code/preprocess_sva.py --case deadlock_v0 --dry-run
```

`deadlock_v4` uses `assertLivenessTimer` and is not supported by this conversion entry point. `VERIFY_ABLATION` defaults to `none`. Check the generated assertions and tool results to determine which properties are active and what has been verified; source-level wiring alone is not a completed verification result.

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
make tltest deadlock_v0
make tltest all
make tltest-help
```

Native L1 uses the client in `Chisel/src/main/scala/nativeL1/`. Its `Chisel/Makefile` target `auto` generates `VerifyTop_all.sv`, which is passed to `Verilog/setup.sh`. Set `NATIVE_L1_TOP` to override the top-file path. TL-Test dependencies and options are described in its [README](code/XiangShan-CoupledL2-TL-Test/README.md). The simulation flow also requires Verilator, CMake, a C++ compiler, and the SQLite development library.

## Waveforms

The table above links each case to its trace. All cases use the small Message Generator profile.
The l2l3_T_TT, l2l3_T_B, l2l3_TT_TT and l2l3_TT_B traces contain selected JasperGold signals and recovered inputs through
the failure cycle. Their monitors track directory writes for block 0.
l2l3_T_TT, l2l3_T_B and l2l3_TT_TT came from grouped searches, and l2l3_TT_B from a single check.
The packaged tops each check one member. New searches can produce
different traces and timings.

The five legality traces show a same-block ProbeAck sent before ReleaseAck. These traces
do not establish a cache defect under a compliant client. The project
notes describe the sequence and the scope of each waveform.

## Scenario figures

- [Probe-blocking scenario](figures/deadlock_v0.png)
- [Same-set replacement and Probe wait](figures/deadlock_v1.png)
- [Same-set contention](figures/deadlock_v2.png)
- [TileLink state scenario](figures/peer_l2_TT-B.png)
- [Data consistency scenario](figures/write_read.png)
- [Shared-copy data scenario](figures/copy_equality.png)

## License notices

Source and dependency licenses are provided in their respective directories. Mulan PSL v2 [license files](code/XiangShan-CoupledL2-Progress/deadlock_v4/Chisel/LICENSE) retain the Chinese and English license text supplied with the sources.

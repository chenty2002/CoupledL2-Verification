# write_read — Write and read back

This project uses two Message Generator clients to drive CoupledL2 instances connected to TLRAM through a HuanCun L3 cache.

## Archived counterexample

[write_read.fst](../write_read.fst) records a 261-cycle failure of `VerifyTop._GEN_1`
on client 1. The small profile includes the SRAM mapping fix and omits
the historical L2 GrantData patch. A stale L3 refill overwrote the
writeback. At cycle 260 (counting from zero), client 1 expected 255 and
received 191. See [cause.txt](../cause.txt) for the sequence.

To check client 1 on the archived RTL, run from this Chisel directory.

```bash
(cd ../Verilog && jg -no_gui -tcl write_read.tcl)
```

The run that exported the waveform checked client 0 first and then
client 1. The check reports 490.2 s of wall time for this 261-cycle
counterexample in the paper's campaign. A separate run with
[write_read.tcl](../Verilog/write_read.tcl) checked only client 1 and found the same
counterexample. Timings and traces can vary.

## Regenerate the RTL

`make auto` overwrites the archived top and generates both client checks.
`VERIFY_MODE` supports `small` and `large`, with `small` as the default.

```bash
make auto
```

- Verification top: `VerifyTop` in `src/test/scala/coupledL2Verification/VerifyTop.scala`.
- Generation entry point: `AutoVerify` in `AutoVerify.scala` in the same directory.
- Message generator: `src/main/scala/messageGenerator/TLMessageGenerator.scala`.
- C-channel sender: `src/main/scala/messageGenerator/MsgGenSourceC.scala`.
- `set_verify.py` processes the generated SystemVerilog. `AutoVerify` copies the result to `../Verilog/`.

Tool versions are specified in `.mill-version` and `build.sc`. The repository includes the sources and dependencies needed by the generation entry point. The patches in `scripts/` do not need to be reapplied first.

See the [repository README](../../../../README.md) for property IDs, check scope, and JasperGold commands.

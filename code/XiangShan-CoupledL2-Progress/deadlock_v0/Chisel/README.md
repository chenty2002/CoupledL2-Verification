# deadlock_v0

This project uses two Message Generator clients to drive CoupledL2 instances connected to TLRAM through a HuanCun L3 cache. In the archived counterexample, one client issues an AcquireBlock request while the other sends repeated legal Hint (PREFETCH_READ) requests for the same line. The Hint stream keeps one L2 MainPipe busy and prevents the L3 Probe from entering its RequestArb, so the waiting MSHR exceeds its 1,000-cycle progress bound.

`VERIFY_MODE` supports `small` and `large`, with `small` as the default. The verification top defaults to `VERIFY_INPUT_MODE=message_generator`; `VERIFY_INPUT_MODE=coupledl2asl1` selects the legacy CoupledL2AsL1 path.

```bash
make auto-l2l3l2
```

- Verification top: `VerifyTop_L2L3L2` in `src/test/scala/coupledL2/VerifyTop.scala`.
- Generation entry point: `AutoVerify_L2L3L2` in `AutoVerify.scala` in the same directory.
- Message generator: `src/main/scala/messageGenerator/TLMessageGenerator.scala`.
- C-channel sender: `src/main/scala/messageGenerator/MsgGenSourceC.scala`.
- Hint input mode: the generator reuses the standard Release-with-store input combination (`in_isAcquire = 0`, `in_store = 1`) for a `Hint` request with `PREFETCH_READ`; ordinary Acquire, Release, and store behavior is unchanged.
- Bounded progress checks: `TimeOut` and `TimeOutAnyChannel` in `src/main/scala/coupledL2/MSHRCtl.scala`, and `L3MSHRTimeout` in `HuanCun/src/main/scala/huancun/Slice.scala`.
- `set_verify.py` processes the generated SystemVerilog; `AutoVerify` copies the result to `../Verilog/`.

Tool versions are specified in `.mill-version` and `build.sc`. The repository includes the sources and dependencies needed by the generation entry point; the patches in `scripts/` do not need to be reapplied first.

See the [repository README](../../../../README.md) for property IDs, check scope, and JasperGold commands.

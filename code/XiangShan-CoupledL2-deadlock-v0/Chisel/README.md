# XiangShan-CoupledL2-deadlock-v0

This project uses two CoupledL2AsL1 clients to drive CoupledL2 instances connected to TLRAM through a HuanCun L3 cache. This is the setup for P1's archived counterexample with a 1,000-cycle progress bound.

`VERIFY_MODE` supports `small` and `large`, with `small` as the default.

```bash
make auto-l2l3l2
```

- Verification top: `VerifyTop_L2L3L2` in `src/test/scala/coupledL2/VerifyTop.scala`.
- Generation entry point: `AutoVerify_L2L3L2` in `AutoVerify.scala` in the same directory.
- CoupledL2AsL1 client: `src/main/scala/coupledL2AsL1/CoupledL2.scala`.
- Bounded progress check: `src/main/scala/coupledL2/MSHRCtl.scala`.
- `set_verify.py` processes the generated SystemVerilog; `AutoVerify` copies the result to `../Verilog/`.

Tool versions are specified in `.mill-version` and `build.sc`. The repository includes the sources and dependencies needed by the generation entry point; the patches in `scripts/` do not need to be reapplied first.

See the [repository README](../../../README.md) for project indices, check scope, and JasperGold commands.

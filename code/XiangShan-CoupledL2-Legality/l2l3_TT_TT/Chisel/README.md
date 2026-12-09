# l2l3_TT_TT — L2/L3 Tip / Tip

This project uses the cache configuration from deadlock_v4 with the small Message Generator profile.
The formal top retains the reset assumption and checks one permission pair
on L2_0 and L3 for block 0. The other L2 need not be idle.

Run `make auto-l2l3l2` here to regenerate `../Verilog/VerifyTop_l2l3_TT_TT.sv`.
The emission step appends [Legality.sv](Legality.sv).
Run `jg -no_gui -tcl verify.tcl` in `../Verilog` to check `VerifyTop.lg.l2l3_TT_TT`.

The [19,447-cycle waveform](../l2l3_TT_TT.fst) ends at the original failure.
See the [case notes](../cause.txt) for the original search, replay inputs and
the early ProbeAck that limits the interpretation of this result.
See the [repository README](../../../../README.md) for all twelve cases.

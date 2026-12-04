# Q3 — L2/L3 Trunk / Branch

This project uses the P5 cache and Message Generator with the small profile.
The formal top retains the reset assumption and checks one permission pair
on L2_0 and L3 for block 0. The other L2 need not be idle.

Run `make auto-l2l3l2` here to regenerate `../Verilog/VerifyTop_Q3.sv`.
The emission step appends [Legality.sv](Legality.sv).
Run `jg -no_gui -tcl verify.tcl` in `../Verilog` to check `VerifyTop.lg.Q3`.

The [37,240-cycle waveform](../Q3.fst) ends at the original failure.
See the [case notes](../cause.txt) for the original search, replay inputs and
the early ProbeAck that limits the interpretation of this result.
See the [repository README](../../../../README.md) for all twelve cases.

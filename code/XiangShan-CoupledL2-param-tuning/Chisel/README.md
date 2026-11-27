# Message Generator parameterized top

The Chisel project connects two Message Generators to two CoupledL2 caches, a shared HuanCun L3 cache, and TileLink RAM. Dependency sources are included under `coupledL2/`.

`ParamVerifyTop` takes a complete parameter candidate and emits the corresponding `param_*` assertions and covers. The assertions begin checking after reset has been sampled on a clock edge. Each cover checks whether its scenario is reachable.

From this directory, run `make verify` for the next candidate or `make auto` for the ordered search and independent recheck. Both targets call the parent directory's Python runner. See the [parameter tuning README](../README.md) for configuration and result rules.

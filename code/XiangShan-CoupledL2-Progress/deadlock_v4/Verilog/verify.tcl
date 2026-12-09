analyze -sv VerifyTop_deadlock_v4.sv LogPerfHelper.v ResetCounter.sv STD_CLKGT_func.v ClockGate.v TLLogWriter.v
elaborate
reset reset
clock clock
set_prove_time_limit 24h
set_engine_threads 16
set_proofgrid_per_engine_max_jobs 32

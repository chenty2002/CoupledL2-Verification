analyze -sv ClockGate.v LogPerfHelper.v ResetCounter.sv STD_CLKGT_func.v TLLogWriter.v VerifyTop_write_read.sv
elaborate -top VerifyTop -bbox_a 300000
clock clock
reset reset
set_engine_threads 2
set_proofgrid_per_engine_max_jobs 1
set_engineJ_max_trace_length 20000
set_max_trace_length 20000
prove -property VerifyTop._GEN_1 -engine_mode J -time_limit 86400s
report
exit

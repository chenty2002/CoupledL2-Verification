.DEFAULT_GOAL := help

.PHONY: tltest tltest-help native-l1 native-l1-help all

.PHONY: verify help ablation-help \
	0 1 2 3 4 5 6 7 Q2 Q3 Q4 Q5 \
	D2 \
	D1 \
	P1 \
	P2 \
	P3 \
	P4 \
	P5 \
	Q1

IDX_FROM_GOALS := $(word 2,$(MAKECMDGOALS))
IDX ?= $(IDX_FROM_GOALS)
VERIFY_MODE ?= small
VERIFY_ABLATION ?= none
TLTEST_CASE_FROM_GOALS := $(word 2,$(MAKECMDGOALS))
TLTEST_CASE ?= $(TLTEST_CASE_FROM_GOALS)
TLTEST_THREADS_BUILD ?= 64
TLTEST_VERIFY_MAX_CYCLE ?= 2000
NATIVE_L1_TOP ?= ../Chisel/VerifyTop_all.sv
XIANGSHAN_ROOT := code

define PRINT_MAPPING
echo "Usage: make verify <ID>  (or: make verify IDX=<ID>)"; \
echo "XiangShan size mode: VERIFY_MODE=small|large (default: $(VERIFY_MODE))"; \
echo "Ablation mode: VERIFY_ABLATION=none|wo-bounded-liveness (default: $(VERIFY_ABLATION))"; \
echo "Example: make verify D1 VERIFY_MODE=large"; \
echo "Example: make verify P1 VERIFY_ABLATION=wo-bounded-liveness"; \
echo "TL-Test baseline: make tltest <case-or-index> (see: make tltest-help)"; \
echo "Native-L1 baseline: make native-l1 (see: make native-l1-help)"; \
echo "Cases P1-P5, D1-D2, Q1-Q5. Q2-Q5 support small only. Numeric aliases:"; \
echo "  0: D2"; \
echo "  1: D1"; \
echo "  2: P1"; \
echo "  3: P2"; \
echo "  4: P3"; \
echo "  5: P4"; \
echo "  6: P5"; \
echo "  7: Q1"; \
echo "P1 uses CoupledL2AsL1. The other cases use Message Generator."; \
echo "Indices 0-7 support VERIFY_MODE=small|large."
endef

define PRINT_ABLATION_MAPPING
echo "Usage: make verify <ID> VERIFY_ABLATION=wo-bounded-liveness"; \
echo "Supported ablation modes:"; \
echo "  none"; \
echo "  wo-bounded-liveness"; \
echo "Applicable cases:"; \
echo "  P1"; \
echo "  P2"; \
echo "  P3"; \
echo "  P4"
endef

define PRINT_TLTEST_MAPPING
echo "Usage: make tltest <case>  (or: make tltest TLTEST_CASE=<case>)"; \
echo "Input supports property ID or numeric alias:"; \
echo "TL-Test simulation projects:"; \
echo "  all: run all TL-Test ablation cases"; \
echo "  0: D2"; \
echo "  1: D1"; \
echo "  2: P1"; \
echo "  3: P2"; \
echo "  4: P3"; \
echo "  5: P4"; \
echo "  6: P5"; \
echo "  7: Q1"; \
echo "Optional: TLTEST_THREADS_BUILD=<n> TLTEST_VERIFY_MAX_CYCLE=<n>"
endef

define PRINT_NATIVE_L1_MAPPING
echo "Usage: make native-l1"; \
echo "Runs Native L1 verification in $(XIANGSHAN_ROOT)/XiangShan-CoupledL2-Native-L1."; \
echo "Optional: NATIVE_L1_TOP=$(NATIVE_L1_TOP)"
endef

help:
	@$(PRINT_MAPPING)

ablation-help:
	@$(PRINT_ABLATION_MAPPING)

tltest-help:
	@$(PRINT_TLTEST_MAPPING)

native-l1-help:
	@$(PRINT_NATIVE_L1_MAPPING)

tltest:
	@case_id="$(TLTEST_CASE)"; \
	tltest_case=""; \
	if [ -z "$$case_id" ]; then \
		case_id="all"; \
	fi; \
	case "$$case_id" in \
		all) tltest_case="all" ;; \
		0) tltest_case="D2" ;; \
		1) tltest_case="D1" ;; \
		2) tltest_case="P1" ;; \
		3) tltest_case="P2" ;; \
		4) tltest_case="P3" ;; \
		5) tltest_case="P4" ;; \
		6) tltest_case="P5" ;; \
		7) tltest_case="Q1" ;; \
		D2|D1|P1|P2|P3|P4|P5|Q1) tltest_case="$$case_id" ;; \
		*) \
			echo "Invalid TLTEST_CASE: $$case_id"; \
			$(PRINT_TLTEST_MAPPING); \
			exit 1 ;; \
	esac; \
	if [ "$$tltest_case" = "all" ]; then \
		tltest_target="coupledL2-verify-all-v3"; \
	else \
		tltest_target="coupledL2-verify-$$tltest_case-v3"; \
	fi; \
	for tool in python mill verilator cmake; do \
		if ! command -v $$tool >/dev/null 2>&1; then \
			echo "Missing required command for TL-Test: $$tool"; \
			exit 1; \
		fi; \
	done; \
	echo "TL-Test target: $$tltest_target"; \
	echo "TLTEST_THREADS_BUILD=$(TLTEST_THREADS_BUILD)"; \
	echo "TLTEST_VERIFY_MAX_CYCLE=$(TLTEST_VERIFY_MAX_CYCLE)"; \
	( cd $(XIANGSHAN_ROOT)/XiangShan-CoupledL2-TL-Test && \
	  $(MAKE) "$$tltest_target" THREADS_BUILD="$(TLTEST_THREADS_BUILD)" VERIFY_MAX_CYCLE="$(TLTEST_VERIFY_MAX_CYCLE)" )

native-l1:
	@for tool in java python mill; do \
		if ! command -v $$tool >/dev/null 2>&1; then \
			echo "Missing required command for Native-L1 ablation: $$tool"; \
			exit 1; \
		fi; \
	done; \
	if ! command -v jg >/dev/null 2>&1; then \
		echo "Missing required command for verification: jg"; \
		exit 1; \
	fi; \
	echo "Compile in $(XIANGSHAN_ROOT)/XiangShan-CoupledL2-Native-L1/Chisel: make auto"; \
	( cd $(XIANGSHAN_ROOT)/XiangShan-CoupledL2-Native-L1/Chisel && $(MAKE) auto ) || exit $$?; \
	echo "Verify in $(XIANGSHAN_ROOT)/XiangShan-CoupledL2-Native-L1/Verilog: ./setup.sh $(NATIVE_L1_TOP)"; \
	( cd $(XIANGSHAN_ROOT)/XiangShan-CoupledL2-Native-L1/Verilog && ./setup.sh "$(NATIVE_L1_TOP)" ) || exit $$?

verify:
	@idx="$(IDX)"; \
	verify_mode="$(VERIFY_MODE)"; \
	verify_ablation="$(VERIFY_ABLATION)"; \
	if [ -z "$$idx" ]; then \
		$(PRINT_MAPPING); \
		exit 1; \
	fi; \
	case "$$verify_mode" in \
		small|large) ;; \
		*) \
			echo "Invalid VERIFY_MODE: $$verify_mode"; \
			echo "Expected VERIFY_MODE=small or VERIFY_MODE=large"; \
			exit 1 ;; \
	esac; \
	case "$$verify_ablation" in \
		none|wo-bounded-liveness) ;; \
		*) \
			echo "Invalid VERIFY_ABLATION: $$verify_ablation"; \
			$(PRINT_ABLATION_MAPPING); \
			exit 1 ;; \
	esac; \
	case "$$idx" in \
		2|P1) dir="XiangShan-CoupledL2-Progress/P1"; auto_target="auto-l2l3l2"; top_file="VerifyTop_P1.sv" ;; \
		3|P2) dir="XiangShan-CoupledL2-Progress/P2"; auto_target="auto-l2l3l2"; top_file="VerifyTop_P2.sv" ;; \
		4|P3) dir="XiangShan-CoupledL2-Progress/P3"; auto_target="auto-l2l3l2"; top_file="VerifyTop_P3.sv" ;; \
		5|P4) dir="XiangShan-CoupledL2-Progress/P4"; auto_target="auto-l2l3l2"; top_file="VerifyTop_P4.sv" ;; \
		6|P5) dir="XiangShan-CoupledL2-Progress/P5"; auto_target="auto-l2l3l2"; top_file="VerifyTop_P5.sv" ;; \
		1|D1) dir="XiangShan-CoupledL2-Consistency/D1"; auto_target="auto"; top_file="VerifyTop_D1.sv" ;; \
		0|D2) dir="XiangShan-CoupledL2-Consistency/D2"; auto_target="auto"; top_file="VerifyTop_D2.sv" ;; \
		7|Q1) dir="XiangShan-CoupledL2-Legality/Q1"; auto_target="auto-l2l3l2"; top_file="VerifyTop_Q1.sv" ;; \
		Q2) dir="XiangShan-CoupledL2-Legality/Q2"; auto_target="auto-l2l3l2"; top_file="VerifyTop_Q2.sv" ;; \
		Q3) dir="XiangShan-CoupledL2-Legality/Q3"; auto_target="auto-l2l3l2"; top_file="VerifyTop_Q3.sv" ;; \
		Q4) dir="XiangShan-CoupledL2-Legality/Q4"; auto_target="auto-l2l3l2"; top_file="VerifyTop_Q4.sv" ;; \
		Q5) dir="XiangShan-CoupledL2-Legality/Q5"; auto_target="auto-l2l3l2"; top_file="VerifyTop_Q5.sv" ;; \
		*) \
			echo "Invalid property ID: $$idx"; \
			$(PRINT_MAPPING); \
			exit 1 ;; \
	esac; \
	project_root="$(XIANGSHAN_ROOT)"; \
	project_path="$$project_root/$$dir"; \
	for tool in java python mill jg; do \
		if ! command -v $$tool >/dev/null 2>&1; then \
			echo "Missing required command: $$tool"; \
			exit 1; \
		fi; \
	done; \
	if [ "$$verify_ablation" = "wo-bounded-liveness" ]; then \
		case "$$idx" in 2|3|4|5|P1|P2|P3|P4) ;; \
			*) echo "This ablation only supports P1 through P4 (indices 2-5)."; exit 1 ;; \
		esac; \
	fi; \
	echo "Selected directory: $$dir"; \
	echo "Selected path: $$project_path"; \
	echo "VERIFY_ABLATION=$$verify_ablation"; \
	echo "VERIFY_MODE=$$verify_mode"; \
	echo "Compile in $$project_path/Chisel: make $$auto_target"; \
	( cd "$$project_path/Chisel" && VERIFY_MODE="$$verify_mode" $(MAKE) $$auto_target ) || exit $$?; \
	if [ ! -s "$$project_path/Verilog/$$top_file" ]; then \
		echo "Missing generated top: $$project_path/Verilog/$$top_file"; \
		exit 1; \
	fi; \
	if [ "$$verify_ablation" = "wo-bounded-liveness" ]; then \
		echo "Apply ablation preprocessing in $$project_path/Verilog"; \
		python code/preprocess_sva.py --root "$(XIANGSHAN_ROOT)" --case "$${dir##*/}" || exit $$?; \
	fi; \
	case "$$idx" in Q2|Q3|Q4|Q5) cd "$$project_path/Verilog" && exec jg -no_gui -tcl verify.tcl; exit 1 ;; esac; \
	echo "Verify in $$project_path/Verilog: ./setup.sh $$top_file"; \
	cd "$$project_path/Verilog" && ./setup.sh "$$top_file"

0 1 2 3 4 5 6 7 Q2 Q3 Q4 Q5 all D2 D1 P1 P2 P3 P4 P5 Q1:
	@:

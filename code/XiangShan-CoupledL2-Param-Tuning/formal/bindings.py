"""Connect tuning monitors to the Generator and L2 TileLink signals."""
from pathlib import Path

HERE = Path(__file__).resolve().parent
L2 = "coupledL2.slices_0"


def row_binding(p):
    directory = L2 + ".directoryTest"

    def resident(address):
        tag, row = divmod(address // 2, p["l2.sets"])
        terms = [f"({directory}.io_stateArray_{row}_{i}!=0 && {directory}.io_tagArray_{row}_{i}=={tag})"
                 for i in range(p["l2.ways"])]
        return "(" + " || ".join(terms) + ")"

    b, c = L2 + ".io_out_b_", L2 + ".io_out_c_"
    ports = dict(
        clock="clock", reset="reset",
        aw1="generatorObserve_0_write", addr1="generatorObserve_0_writeAddress", row1="generatorObserve_0_writeRow",
        aw2=directory + ".io_tagWReq_valid",
        addr2="{" + directory + ".io_tagWReq_bits_wtag," + directory + ".io_tagWReq_bits_set,1'b0}",
        row2=directory + ".io_tagWReq_bits_set",
        both_resident=resident(0) + " && " + resident(4),
        bprobe=b+"valid && "+b+"ready", baddr=b+"bits_address", bsrc=b+"bits_source",
        cack=f"{c}valid && {c}ready && ({c}bits_opcode==4 || {c}bits_opcode==5)",
        cdata=c+"bits_opcode==5", caddr=c+"bits_address", csrc=c+"bits_source",
    )
    connections = ",\n  ".join(f".{port}({value})" for port, value in ports.items())
    row_width = (p["l1.ways"] * p["l1.sets"] - 1).bit_length()
    return (f"bind VerifyTop RowProbe #(.W({p['ram.width']}), .GEN_ROW_WIDTH({row_width})) "
            f"rowprobe(\n  {connections});\n")


def burst_binding(p):
    result = []
    for i in range(4):
        if i < 2:
            prefix = f"generatorObserve_{i}_"
            a_fire, a_op = prefix + "aFire", prefix + "aOpcode"
            d_fire, d_op = prefix + "dFire", prefix + "dOpcode"
            source, address, response = (prefix + key for key in ("aSource", "aAddress", "dSource"))
        else:
            link = (L2 if i == 2 else "coupledL2_1.slices_0") + ".io_out_"
            a_fire, a_op = f"{link}a_valid && {link}a_ready", link + "a_bits_opcode"
            d_fire, d_op = f"{link}d_valid && {link}d_ready", link + "d_bits_opcode"
            source, address, response = (link + key for key in ("a_bits_source", "a_bits_address", "d_bits_source"))
        issue = f"{a_fire} && ({a_op}==6 || {a_op}==7)"
        grant = f"{d_fire} && ({d_op}==4 || {d_op}==5)"
        result.append(f"bind VerifyTop Burst #(.W({p['ram.width']})) stream{i}("
                      f"clock,reset,{issue},{source},{address},{grant},{response});")
    result.append("bind VerifyTop BothClients overlap(clock,reset,{stream0.done,stream1.done,stream2.done,stream3.done});")
    return "\n".join(result) + "\n"

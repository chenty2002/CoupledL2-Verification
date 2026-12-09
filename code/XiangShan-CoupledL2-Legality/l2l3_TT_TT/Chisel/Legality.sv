module LG(input wire clock,reset,
input wire  m0,
input wire  t0,
input wire [1:0] mask0,
input wire [1:0] val0,
input wire  way0,
input wire  zero0,
input wire  b0,
input wire  g0,
input wire  m1,
input wire  t1,
input wire [1:0] mask1,
input wire [1:0] val1,
input wire  way1,
input wire  zero1,
input wire  b1,
input wire  g1,
input wire  m2,
input wire  t2,
input wire [1:0] mask2,
input wire [1:0] val2,
input wire  way2,
input wire  zero2,
input wire  b2);
reg z00;reg [1:0] st00;
always @(posedge clock) if(reset) begin z00<=0;st00<=0;end else begin
 if(m0 && mask0[0]) st00<=val0;
 if(t0 && way0==0) z00<=zero0; end
reg z01;reg [1:0] st01;
always @(posedge clock) if(reset) begin z01<=0;st01<=0;end else begin
 if(m0 && mask0[1]) st01<=val0;
 if(t0 && way0==1) z01<=zero0; end
wire B0 = (z00 && st00==1) || (z01 && st01==1);
wire T0 = (z00 && st00==2) || (z01 && st01==2);
wire TT0 = (z00 && st00==3) || (z01 && st01==3);
wire N0 = !(B0||T0||TT0);
reg [1:0] hist0; always @(posedge clock) hist0 <= reset ? 3 : {hist0[0], b0};
wire idle0 = !b0 && hist0==0;
reg z10;reg [1:0] st10;
always @(posedge clock) if(reset) begin z10<=0;st10<=0;end else begin
 if(m1 && mask1[0]) st10<=val1;
 if(t1 && way1==0) z10<=zero1; end
reg z11;reg [1:0] st11;
always @(posedge clock) if(reset) begin z11<=0;st11<=0;end else begin
 if(m1 && mask1[1]) st11<=val1;
 if(t1 && way1==1) z11<=zero1; end
wire B1 = (z10 && st10==1) || (z11 && st11==1);
wire T1 = (z10 && st10==2) || (z11 && st11==2);
wire TT1 = (z10 && st10==3) || (z11 && st11==3);
wire N1 = !(B1||T1||TT1);
reg [1:0] hist1; always @(posedge clock) hist1 <= reset ? 3 : {hist1[0], b1};
wire idle1 = !b1 && hist1==0;
reg z20;reg [1:0] st20;
always @(posedge clock) if(reset) begin z20<=0;st20<=0;end else begin
 if(m2 && mask2[0]) st20<=val2;
 if(t2 && way2==0) z20<=zero2; end
reg z21;reg [1:0] st21;
always @(posedge clock) if(reset) begin z21<=0;st21<=0;end else begin
 if(m2 && mask2[1]) st21<=val2;
 if(t2 && way2==1) z21<=zero2; end
wire B2 = (z20 && st20==1) || (z21 && st21==1);
wire T2 = (z20 && st20==2) || (z21 && st21==2);
wire TT2 = (z20 && st20==3) || (z21 && st21==3);
wire N2 = !(B2||T2||TT2);
reg [1:0] hist2; always @(posedge clock) hist2 <= reset ? 3 : {hist2[0], b2};
wire idle2 = !b2 && hist2==0;
wire violation = idle0 && idle2 && TT0 && TT2;
always @(posedge clock) if (!reset) l2l3_TT_TT: assert (!violation);
endmodule
bind VerifyTop LG lg(
clock,
reset,
coupledL2.slices_0.directory.io_metaWReq_valid && coupledL2.slices_0.directory.io_metaWReq_bits_set==0,
coupledL2.slices_0.directory.io_tagWReq_valid && coupledL2.slices_0.directory.io_tagWReq_bits_set==0,
coupledL2.slices_0.directory.io_metaWReq_bits_wayOH,
coupledL2.slices_0.directory.io_metaWReq_bits_wmeta_state,
coupledL2.slices_0.directory.io_tagWReq_bits_way,
coupledL2.slices_0.directory.io_tagWReq_bits_wtag==0,
(coupledL2.slices_0.directory.io_msInfo_0_valid && coupledL2.slices_0.directory.io_msInfo_0_bits_set==0) || (coupledL2.slices_0.directory.io_msInfo_1_valid && coupledL2.slices_0.directory.io_msInfo_1_bits_set==0) || (coupledL2.slices_0.directory.io_msInfo_2_valid && coupledL2.slices_0.directory.io_msInfo_2_bits_set==0) || (coupledL2.slices_0.directory.io_msInfo_3_valid && coupledL2.slices_0.directory.io_msInfo_3_bits_set==0) || (coupledL2.slices_0.reqArb.task_s1_valid && coupledL2.slices_0.reqArb.io_dirRead_s1_bits_set==0) || (coupledL2.slices_0.mainPipe.io_taskFromArb_s2_valid && coupledL2.slices_0.mainPipe.io_taskFromArb_s2_bits_set==0) || (coupledL2.slices_0.mainPipe.task_s3_valid && coupledL2.slices_0.mainPipe.task_s3_bits_set==0),
(messageGenerators.valid_0 && messageGenerators.address_0==0 && messageGenerators.permission_0==2) || (messageGenerators.valid_1 && messageGenerators.address_1==0 && messageGenerators.permission_1==2) || (messageGenerators.valid_2 && messageGenerators.address_2==0 && messageGenerators.permission_2==2) || (messageGenerators.valid_3 && messageGenerators.address_3==0 && messageGenerators.permission_3==2),
coupledL2_1.slices_0.directory.io_metaWReq_valid && coupledL2_1.slices_0.directory.io_metaWReq_bits_set==0,
coupledL2_1.slices_0.directory.io_tagWReq_valid && coupledL2_1.slices_0.directory.io_tagWReq_bits_set==0,
coupledL2_1.slices_0.directory.io_metaWReq_bits_wayOH,
coupledL2_1.slices_0.directory.io_metaWReq_bits_wmeta_state,
coupledL2_1.slices_0.directory.io_tagWReq_bits_way,
coupledL2_1.slices_0.directory.io_tagWReq_bits_wtag==0,
(coupledL2_1.slices_0.directory.io_msInfo_0_valid && coupledL2_1.slices_0.directory.io_msInfo_0_bits_set==0) || (coupledL2_1.slices_0.directory.io_msInfo_1_valid && coupledL2_1.slices_0.directory.io_msInfo_1_bits_set==0) || (coupledL2_1.slices_0.directory.io_msInfo_2_valid && coupledL2_1.slices_0.directory.io_msInfo_2_bits_set==0) || (coupledL2_1.slices_0.directory.io_msInfo_3_valid && coupledL2_1.slices_0.directory.io_msInfo_3_bits_set==0) || (coupledL2_1.slices_0.reqArb.task_s1_valid && coupledL2_1.slices_0.reqArb.io_dirRead_s1_bits_set==0) || (coupledL2_1.slices_0.mainPipe.io_taskFromArb_s2_valid && coupledL2_1.slices_0.mainPipe.io_taskFromArb_s2_bits_set==0) || (coupledL2_1.slices_0.mainPipe.task_s3_valid && coupledL2_1.slices_0.mainPipe.task_s3_bits_set==0),
(messageGenerators_1.valid_0 && messageGenerators_1.address_0==0 && messageGenerators_1.permission_0==2) || (messageGenerators_1.valid_1 && messageGenerators_1.address_1==0 && messageGenerators_1.permission_1==2) || (messageGenerators_1.valid_2 && messageGenerators_1.address_2==0 && messageGenerators_1.permission_2==2) || (messageGenerators_1.valid_3 && messageGenerators_1.address_3==0 && messageGenerators_1.permission_3==2),
l3.slices_0.directory.io_dirWReq_valid && l3.slices_0.directory.io_dirWReq_bits_set==0,
l3.slices_0.directory.io_tagWReq_valid && l3.slices_0.directory.io_tagWReq_bits_set==0,
2'b01 << l3.slices_0.directory.io_dirWReq_bits_way,
l3.slices_0.directory.io_dirWReq_bits_data_state,
l3.slices_0.directory.io_tagWReq_bits_way,
l3.slices_0.directory.io_tagWReq_bits_tag==0,
(l3.slices_0.ms_0.io_status_valid && l3.slices_0.ms_0.io_status_bits_set==0) || (l3.slices_0.ms_1.io_status_valid && l3.slices_0.ms_1.io_status_bits_set==0) || (l3.slices_0.ms_2.io_status_valid && l3.slices_0.ms_2.io_status_bits_set==0) || (l3.slices_0.ms_3.io_status_valid && l3.slices_0.ms_3.io_status_bits_set==0) || (l3.slices_0.ms_4.io_status_valid && l3.slices_0.ms_4.io_status_bits_set==0) || (l3.slices_0.ms_5.io_status_valid && l3.slices_0.ms_5.io_status_bits_set==0) || (l3.slices_0.ms_6.io_status_valid && l3.slices_0.ms_6.io_status_bits_set==0) || (l3.slices_0.ms_7.io_status_valid && l3.slices_0.ms_7.io_status_bits_set==0)
);

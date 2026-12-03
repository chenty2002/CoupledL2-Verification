module Correlate(input clock,reset, tracking,qualifies,finish,input [8:0] waiter,read_source,
 input retire,start_new,input [7:0] retired_byte,grant_byte,input grant_data);
  // Remember a read of the waiter's LAST byte while a different line starts refilling.
  reg sampled;
  reg [7:0] payload;
  reg [8:0] sampled_source;
  always @(posedge clock) begin
    if(reset || !tracking || finish) sampled<=0;
    else if(qualifies && retire && start_new && read_source==waiter) begin
      sampled<=1; sampled_source<=waiter; payload<=retired_byte;
    end
  end
  wire delivery=finish && qualifies && sampled && waiter==sampled_source && grant_data;
  correct_delivery: assert property (@(posedge clock) disable iff(reset)
       !delivery || grant_byte==payload);
  crossed_refill_delivery: cover property (@(posedge clock) disable iff(reset)
       delivery && grant_byte==payload);
endmodule

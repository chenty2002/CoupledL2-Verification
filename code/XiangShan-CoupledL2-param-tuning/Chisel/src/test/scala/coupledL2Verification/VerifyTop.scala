package coupledL2Verification

import chisel3._
import circt.stage.ChiselStage
import chisel3.experimental.SourceInfo
import chisel3.ltl.{AssertProperty, CoverProperty}
import chisel3.util._
import chisel3.util.experimental.BoringUtils
import chiselFv.ResetCounter
import coupledL2._
import coupledL2.MetaData._
import coupledL2.tl2tl.{Slice => L2Slice, _}
import messageGenerator.{MessageGeneratorParam, TLMessageGenerator}
import freechips.rocketchip.diplomacy._
import freechips.rocketchip.tile.MaxHartIdBits
import freechips.rocketchip.tilelink._
import huancun._
import org.chipsalliance.cde.config._
import utility._

import java.io.File


object baseConfig {
  def apply(maxHartIdBits: Int) = {
    new Config((_, _, _) => {
      case MaxHartIdBits => maxHartIdBits
    })
  }
}

case class TuningParams(
  l1Ways: Int = 2, l1Sets: Int = 2, l1Mshrs: Int = 4,
  l2Ways: Int = 2, l2Sets: Int = 4, l2Mshrs: Int = 4,
  l3Ways: Int = 2, l3Sets: Int = 4, l3Mshrs: Int = 6,
  ramWidth: Int = 5
) {
  private def power2(x: Int): Boolean = x > 0 && (x & (x - 1)) == 0
  require(ramWidth >= 5 && ramWidth <= 32, "ram.width must be in 5..32")
  require(l1Mshrs <= 16, "l1.mshrs must be <= 16 (Message Generator source IDs)")
  for ((layer, ways, sets, mshrs, minimum) <- Seq(
    ("l1", l1Ways, l1Sets, l1Mshrs, 2),
    ("l2", l2Ways, l2Sets, l2Mshrs, 2),
    ("l3", l3Ways, l3Sets, l3Mshrs, 2)
  )) {
    require(ways >= 2, s"$layer.ways must be >= 2")
    require(sets >= 2 && power2(sets), s"$layer.sets must be a power of two >= 2")
    require(mshrs >= minimum, s"$layer.mshrs must be >= $minimum")
    require(ramWidth - log2Ceil(sets) - 1 > 0, s"$layer.tagBits must be positive")
    require((BigInt(1) << ramWidth) >= 4 * sets, s"ram.width cannot cover $layer sets and two tags")
  }
}

class VerifyTop(tuning: TuningParams)
               (implicit p: Parameters) extends LazyModule {
  // Necessary for the two real tag-write rows observed by isolated_row_probe_ack.
  private def probeRow(address: Int, sets: Int): Int = (address / 2) % sets
  require(probeRow(0, tuning.l1Sets) == probeRow(4, tuning.l1Sets) &&
    probeRow(0, tuning.l2Sets) != probeRow(4, tuning.l2Sets),
    "isolated_row_probe_ack requires addresses 0 and 4 in one Message Generator set and distinct L2 rows")
  require(tuning.l3Sets >= tuning.l2Sets,
    "l3.sets must be >= l2.sets")

  // Two Message Generators, each connected to a private L2, share one L3 and RAM.
  override lazy val desiredName: String = "VerifyTop"
  val delayFactor = 0.2
  val cacheParams = p(L2ParamKey)
  val nrL2 = 2

  // Keep l1.* as the search interface for generator geometry and transaction slots.
  val messageGenerators = (0 until nrL2).map(i => LazyModule(new TLMessageGenerator(
    MessageGeneratorParam(
      name = s"msgGen$i",
      sets = tuning.l1Sets,
      ways = tuning.l1Ways,
      blockBytes = 2,
      channelBytes = TLChannelBeatBytes(1),
      sourceIdRange = IdRange(0, tuning.l1Mshrs),
      ordinaryEntries = tuning.l1Mshrs,
      retainedGrantCopy = true,
      reqField = Seq(AliasField(2)),
      respKey = cacheParams.respKey,
      supportsProbe = Some(TransferSizes(2)),
      minLatency = 1
    )
  )))
  val req_nodes = messageGenerators.map(_.node)

  val coupledL2 = (0 until nrL2).map(i => LazyModule(new TL2TLCoupledL2()(baseConfig(1).alter((_, here, _) => {
    case L2ParamKey => L2Param(
      name = s"l2$i",
      ways = tuning.l2Ways,
      sets = tuning.l2Sets,
      blockBytes = 2,
      channelBytes = TLChannelBeatBytes(1),
      mshrs = tuning.l2Mshrs,
      clientCaches = Seq(L1Param(aliasBitsOpt = Some(2))),
      echoField = Seq(DirtyField()),
      hartId = i,
    )
    case huancun.BankBitsKey => 0
    case LogUtilsOptionsKey => LogUtilsOptions(
      false,
      here(L2ParamKey).enablePerf,
      here(L2ParamKey).FPGAPlatform
    )
    case PerfCounterOptionsKey => PerfCounterOptions(
      here(L2ParamKey).enablePerf && !here(L2ParamKey).FPGAPlatform,
      here(L2ParamKey).enableRollingDB && !here(L2ParamKey).FPGAPlatform,
      XSPerfLevel.withName("VERBOSE"),
      i
    )
  }))))
  val l2_nodes = coupledL2.map(_.node)

  val l3 = LazyModule(new HuanCun()(baseConfig(1).alter((_, here, _) => {
    case HCCacheParamsKey => HCCacheParameters(
      name = "L3",
      level = 3,
      ways = tuning.l3Ways,
      sets = tuning.l3Sets,
      blockBytes = 2,
      channelBytes = TLChannelBeatBytes(1),
      mshrs = tuning.l3Mshrs,
      inclusive = false,
      clientCaches = (0 until nrL2).map(_ =>
        CacheParameters(
          name = s"l2",
          sets = tuning.l2Sets,
          ways = tuning.l2Ways + 2,
          blockGranularity = log2Ceil(tuning.l2Sets),
          blockBytes = 2
        ),
      ),
      echoField = Seq(DirtyField()),
      simulation = true
    )
    case LogUtilsOptionsKey => LogUtilsOptions(
      here(HCCacheParamsKey).enableDebug,
      here(HCCacheParamsKey).enablePerf,
      here(HCCacheParamsKey).FPGAPlatform
    )
    case PerfCounterOptionsKey => PerfCounterOptions(
      here(HCCacheParamsKey).enablePerf && !here(HCCacheParamsKey).FPGAPlatform,
      false,
      XSPerfLevel.withName("VERBOSE"),
      0
    )
  })))

  val xbar = TLXbar()
  val ram = LazyModule(new TLRAM(AddressSet(0, (BigInt(1) << tuning.ramWidth) - 1), beatBytes = 1))

  req_nodes.zip(l2_nodes).zipWithIndex.foreach {
    case ((req, l2), i) => l2 :=
      TLLogger(s"L2_MsgGen[$i]", !cacheParams.FPGAPlatform && cacheParams.enableTLLog) :=
      TLBuffer() := req
  }

  l2_nodes.zipWithIndex map {
    case(l2, i) => xbar :=
      TLLogger(s"L3_L2[${i}]", !cacheParams.FPGAPlatform && cacheParams.enableTLLog) :=
      TLBuffer() := l2
  }

  ram.node :=
    TLXbar() :=*
      TLFragmenter(1, 2) :=*
      TLCacheCork() :=*
      TLDelayer(delayFactor) :=*
      TLLogger(s"MEM_L3", !cacheParams.FPGAPlatform && cacheParams.enableTLLog) :=*
      l3.node :=* xbar

  lazy val module = new LazyModuleImp(this) {
    coupledL2.foreach { l2 =>
      l2.module.io.debugTopDown <> DontCare
      l2.module.io.hartId := DontCare
      l2.module.io.pfCtrlFromCore := DontCare
      l2.module.io.l2_tlb_req <> DontCare
    }

    val io = IO(Vec(nrL2, new Bundle {
      val inputValid = Input(Bool())
      val inputAddr = Input(UInt(tuning.ramWidth.W))
      val inputNeedT = Input(Bool())
      val inputRequestType = Input(Bool()) // false: Acquire, true: Release
      val inputStore = Input(Bool())
      val inputData = Input(UInt(16.W))
    }))
    val generatorObserve = IO(Output(Vec(nrL2, new Bundle {
      val live = UInt(tuning.l1Mshrs.W)
      val take = UInt(tuning.l1Mshrs.W)
      val write = Bool()
      val writeAddress = UInt(tuning.ramWidth.W)
      val writeSet = UInt(log2Ceil(tuning.l1Sets).W)
      val aFire = Bool()
      val aOpcode = UInt(3.W)
      val aSource = UInt(log2Ceil(tuning.l1Mshrs).W)
      val aAddress = UInt(tuning.ramWidth.W)
      val dFire = Bool()
      val dOpcode = UInt(3.W)
      val dSource = UInt(log2Ceil(tuning.l1Mshrs).W)
    })))
    messageGenerators.zipWithIndex.foreach { case (generator, i) =>
      generator.module.io.in_valid := io(i).inputValid
      generator.module.io.in_addr := io(i).inputAddr
      generator.module.io.in_isAcquire := !io(i).inputRequestType
      generator.module.io.in_param := io(i).inputNeedT
      generator.module.io.in_store := io(i).inputStore
      generator.module.io.in_data := io(i).inputData
      dontTouch(generator.module.io)
    }

    // Enable parameter assertions after reset has been sampled on a clock edge.
    private val resetCounter = Module(new ResetCounter)
    resetCounter.io.clk := clock
    resetCounter.io.reset := reset

    private def paramAssert(condition: Bool, label: String)(implicit sourceInfo: SourceInfo): Unit = {
      when(resetCounter.io.notChaos) {
        AssertProperty(condition, label)
      }
    }

    // Observe slot state across clock edges. Compare the transaction key on allocation.
    def checkSlot(valid: Bool, set: UInt, tag: UInt, take: Bool, allocatedSet: UInt,
                  allocatedTag: UInt, release: Bool, suffix: String): Unit = {
      val wasLive = RegNext(valid, false.B)
      val took = RegNext(take, false.B)
      val retired = RegNext(valid && release, false.B)
      paramAssert(!take || !valid, s"param_slot_idle__$suffix")
      paramAssert(!took || (valid && set === RegNext(allocatedSet) &&
        tag === RegNext(allocatedTag)), s"param_slot_install__$suffix")
      paramAssert(valid === (took || (wasLive && !retired)), s"param_slot_retire__$suffix")
    }

    // Track accepted Acquires and the final beat of the matching Grant on the same link.
    def checkLink(acquire: Bool, request: TLBundleA, grantFire: Bool, resp: TLBundleD,
                  entries: Int, suffix: String): Unit = {
      val grantData = resp.opcode === TLMessages.GrantData
      val grant = grantFire && (grantData || resp.opcode === TLMessages.Grant)
      paramAssert((!acquire || request.source < entries.U) && (!grant || resp.source < entries.U),
        s"param_link_source__$suffix")
      val completed = (0 until entries).map { i =>
        val pending = RegInit(false.B)
        val second = RegInit(false.B)
        val size = Reg(UInt(request.size.getWidth.W))
        val firstSink = Reg(UInt(resp.sink.getWidth.W))
        val issue = acquire && request.source === i.U
        val beat = grant && resp.source === i.U
        val last = !grantData || second
        paramAssert(!beat || (pending && resp.size === size &&
          (!second || (grantData && resp.sink === firstSink))), s"param_link_match__${suffix}_$i")
        paramAssert(!issue || !pending || (beat && last), s"param_link_reuse__${suffix}_$i")
        when(beat) {
          when(last) { pending := false.B; second := false.B }
            .otherwise { second := true.B; firstSink := resp.sink }
        }
        when(issue) { pending := true.B; second := false.B; size := request.size }
        beat && pending && last
      }
      CoverProperty(completed.reduce(_ || _), s"param_cover_link_complete__$suffix")
    }

    def checkSlice(slice: L2Slice, layer: String, index: Int,
                   ways: Int, sets: Int, mshrs: Int): Unit = {
      val tagWrite = BoringUtils.bore(slice.directory.io.tagWReq)
      // A valid tag write must select a configured way.
      paramAssert(!tagWrite.valid || tagWrite.bits.way < ways.U,
        s"param_way_index__${layer}_$index")

      val tags = BoringUtils.bore(slice.directoryTest.io.tagArray)
      val states = BoringUtils.bore(slice.directoryTest.io.stateArray)
      val selectedSet = BoringUtils.bore(slice.sinkA.io.task.bits.set)
      val oldTags = RegNext(tags(tagWrite.bits.set))
      val wrote = RegNext(tagWrite.valid, false.B)
      val writtenSet = RegNext(tagWrite.bits.set)
      val writtenWay = RegNext(tagWrite.bits.way)
      // A tag write must preserve the other ways in its set.
      for (way <- 0 until ways) {
        paramAssert(!wrote || writtenWay === way.U ||
          tags(writtenSet)(way) === oldTags(way),
          s"param_way_isolation__${layer}_${index}_$way")
      }
      // Two live ways in the observed set must have different tags.
      for (left <- 0 until ways; right <- left + 1 until ways) {
        paramAssert(states(selectedSet)(left) === INVALID ||
          states(selectedSet)(right) === INVALID ||
          tags(selectedSet)(left) =/= tags(selectedSet)(right),
          s"param_unique_live_tag__${layer}_${index}_${left}_$right")
      }

      val inA = slice.sinkA.io.a
      val inValid = BoringUtils.bore(inA.valid)
      val inReady = BoringUtils.bore(inA.ready)
      val address = BoringUtils.bore(inA.bits.address)
      val taskValid = BoringUtils.bore(slice.sinkA.io.task.valid)
      val taskReady = BoringUtils.bore(slice.sinkA.io.task.ready)
      // Cover an internal request handshake for every configured set.
      for (set <- 0 until sets) {
        CoverProperty(taskValid && taskReady && selectedSet === set.U,
          s"param_cover_set__${layer}_${index}_$set")
      }
      // Cover ways 0 and 1 being live in the observed set.
      CoverProperty(
        states(selectedSet)(0) =/= INVALID && states(selectedSet)(1) =/= INVALID,
        s"param_cover_two_ways__${layer}_$index")
      val task = slice.sinkA.io.task
      val taskSet = BoringUtils.bore(task.bits.set)
      val taskTag = BoringUtils.bore(task.bits.tag)
      val taskOff = BoringUtils.bore(task.bits.off)
      val decodedA = !inValid || !inReady ||
        (taskSet === address(log2Ceil(sets), 1) &&
         taskTag === (address >> (log2Ceil(sets) + 1)).asUInt &&
         taskOff === address(0))
      // On an A handshake, task set/tag/offset must match the address split.
      paramAssert(decodedA, s"param_address_decode__${layer}_$index")

      val outA = slice.io.out.a
      val outValid = BoringUtils.bore(outA.valid)
      val outBits = BoringUtils.bore(outA.bits)
      val blockRequest = outValid &&
        (outBits.opcode === TLMessages.AcquireBlock ||
         outBits.opcode === TLMessages.AcquirePerm)
      // A valid AcquireBlock/AcquirePerm must be aligned to a two-byte block.
      paramAssert(!blockRequest || outBits.address(0) === 0.U,
        s"param_block_boundary__${layer}_$index")
      // Block Acquires use size=1, a two-byte transfer.
      paramAssert(!blockRequest || outBits.size === 1.U,
        s"param_block_size__${layer}_$index")
      // Block Acquires use mask=1 on the one-byte beat.
      paramAssert(!blockRequest || outBits.mask === 1.U,
        s"param_beat_shape__${layer}_$index")

      val slots = (0 until mshrs).map { i =>
        (BoringUtils.bore(slice.mshrCtl.mshrs(i).io.status.valid),
         BoringUtils.bore(slice.mshrCtl.mshrs(i).io.status.bits.set),
         BoringUtils.bore(slice.mshrCtl.mshrs(i).io.status.bits.reqTag))
      }
      for (i <- 0 until mshrs) {
        val port = slice.mshrCtl.mshrs(i).io
        checkSlot(slots(i)._1, slots(i)._2, slots(i)._3, BoringUtils.bore(port.alloc.valid),
          BoringUtils.bore(port.alloc.bits.task.set), BoringUtils.bore(port.alloc.bits.task.tag),
          BoringUtils.bore(port.status.bits.will_free), s"${layer}_${index}_$i")
      }

      val occupied = PopCount(slots.map(_._1))
      // The observed ordinary MSHR occupancy must fit the configured count.
      paramAssert(occupied <= mshrs.U, s"param_mshr_capacity__${layer}_$index")
      val alloc = BoringUtils.bore(slice.mshrCtl.io.fromMainPipe.mshr_alloc_s3.valid)
      val allocId = BoringUtils.bore(slice.mshrCtl.io.toMainPipe.mshr_alloc_ptr)
      // Check allocation range and a free target slot, without eventual completion.
      paramAssert(!alloc || (allocId < mshrs.U && !VecInit(slots.map(_._1))(allocId)),
        s"param_mshr_progress__${layer}_$index")
      if (layer == "l2") {
        val allocation = BoringUtils.bore(slice.mshrCtl.io.fromMainPipe.mshr_alloc_s3)
        // Cover this L2 allocating an MSHR for an A-channel directory miss.
        CoverProperty(allocation.valid && allocation.bits.task.fromA &&
          !allocation.bits.dirResult.hit, s"param_cover_miss__l2_$index")
      }
      // Two valid MSHRs must not track the same set/tag.
      for (left <- 0 until mshrs; right <- left + 1 until mshrs) {
        val (validA, setA, tagA) = slots(left)
        val (validB, setB, tagB) = slots(right)
        paramAssert(!(validA && validB && setA === setB && tagA === tagB),
          s"param_mshr_unique__${layer}_${index}_${left}_$right")
      }
      // Cover at least two ordinary MSHRs being valid together.
      CoverProperty(occupied >= 2.U,
        s"param_cover_two_mshrs__${layer}_$index")

      val aValid = BoringUtils.bore(slice.io.out.a.valid)
      val aReady = BoringUtils.bore(slice.io.out.a.ready)
      val aBits = BoringUtils.bore(slice.io.out.a.bits).asUInt
      val stalled = RegNext(aValid && !aReady, false.B)
      val previous = RegNext(aBits)
      // Keep A valid and its payload stable after a stalled cycle.
      paramAssert(!stalled || (aValid && aBits === previous),
        s"param_beat_stable__${layer}_$index")
      // A admission accounts for both pipeline reservations and resident MSHRs.
      val reservations = slice.mshrCtl.io.pipeStatusVec.map(v => BoringUtils.bore(v.valid))
      val pressure = (occupied +& PopCount(reservations)) >= (mshrs - 1).U
      paramAssert(!pressure || !BoringUtils.bore(slice.reqArb.io.sinkA.ready),
        s"param_a_backpressure__${layer}_$index")

      val outerD = slice.io.out.d
      checkLink(blockRequest && aReady, outBits,
        BoringUtils.bore(outerD.valid) && BoringUtils.bore(outerD.ready),
        BoringUtils.bore(outerD.bits), mshrs, s"${layer}_$index")

      val cValid = BoringUtils.bore(slice.io.out.c.valid)
      val cReady = BoringUtils.bore(slice.io.out.c.ready)
      val cBits = BoringUtils.bore(slice.io.out.c.bits)
      val cStalled = RegNext(cValid && !cReady, false.B)
      val cPrevious = RegNext(cBits.asUInt)
      // Keep C valid and its payload stable after a stalled cycle.
      paramAssert(!cStalled || (cValid && cBits.asUInt === cPrevious),
        s"param_beat_stable__${layer}_${index}_c")
      // Valid C messages must transfer at most two bytes.
      paramAssert(!cValid || cBits.size <= 1.U,
        s"param_beat_shape__${layer}_${index}_c")
      val dValid = BoringUtils.bore(slice.io.in.d.valid)
      val dReady = BoringUtils.bore(slice.io.in.d.ready)
      val dBits = BoringUtils.bore(slice.io.in.d.bits)
      val dStalled = RegNext(dValid && !dReady, false.B)
      val dPrevious = RegNext(dBits.asUInt)
      // Keep D valid and its payload stable after a stalled cycle.
      paramAssert(!dStalled || (dValid && dBits.asUInt === dPrevious),
        s"param_beat_stable__${layer}_${index}_d")
      // Valid D messages must transfer at most two bytes.
      paramAssert(!dValid || dBits.size <= 1.U,
        s"param_beat_shape__${layer}_${index}_d")
    }

    // The l1 property suffix denotes Message Generator state, matching the search keys.
    def checkGenerator(generator: TLMessageGenerator, index: Int): Unit = {
      val m = generator.module
      val ways = tuning.l1Ways
      val sets = tuning.l1Sets
      val entries = tuning.l1Mshrs
      val lines = ways * sets
      val addresses = BoringUtils.bore(m.address)
      val valid = BoringUtils.bore(m.valid)
      val states = BoringUtils.bore(m.state)
      val releases = BoringUtils.bore(m.releaseState)
      val requestAddresses = BoringUtils.bore(m.reqAddr)
      val commit = BoringUtils.bore(m.commit)
      val commitLine = BoringUtils.bore(m.commitLine)
      val commitIndex = BoringUtils.bore(m.commitIndex)
      val bufferPermissions = BoringUtils.bore(m.bufferPerm)
      val allocate = BoringUtils.bore(m.allocate)
      val explicitRelease = BoringUtils.bore(m.explicitRelease)
      val allocationIndex = BoringUtils.bore(m.alloc)
      val busy = VecInit((0 until entries).map(i => states(i) =/= 0.U || releases(i) =/= 0.U))
      def addressSet(address: UInt): UInt = address(log2Ceil(sets), 1)
      val selectedSet = addressSet(io(index).inputAddr)
      val acquireLive = VecInit((0 until entries).map(i => states(i) =/= m.idle))
      val acquireTake = VecInit((0 until entries).map(i => allocate && allocationIndex === i.U))
      val retire = BoringUtils.bore(m.retireAcquire)
      val inputBase = BoringUtils.bore(m.inputBase)
      def addressTag(address: UInt): UInt = address >> (log2Ceil(sets) + 1)
      for (i <- 0 until entries) {
        val address = requestAddresses(i)
        checkSlot(acquireLive(i), addressSet(address), addressTag(address), acquireTake(i),
          addressSet(inputBase), addressTag(inputBase), retire(i), s"l1_${index}_$i")
      }
      paramAssert(!busy.asUInt.andR || !(allocate || explicitRelease),
        s"param_a_backpressure__l1_$index")

      val observed = generatorObserve(index)
      observed.live := acquireLive.asUInt
      observed.take := acquireTake.asUInt

      paramAssert(!commit || commitLine < lines.U, s"param_way_index__l1_$index")
      val writesAddress = commit && bufferPermissions(commitIndex) =/= 0.U && !valid(commitLine)
      observed.write := writesAddress
      observed.writeAddress := requestAddresses(commitIndex)
      observed.writeSet := commitLine / ways.U
      val wrote = RegNext(writesAddress, false.B)
      val writtenLine = RegNext(commitLine)
      val oldAddresses = RegNext(addresses)
      // Only the selected row can change its stored address during a directory commit.
      for (way <- 0 until ways) {
        val row = (writtenLine / ways.U) * ways.U + way.U
        paramAssert(!wrote || writtenLine === row || addresses(row) === oldAddresses(row),
          s"param_way_isolation__l1_${index}_$way")
      }
      for (left <- 0 until ways; right <- left + 1 until ways) {
        val a = selectedSet * ways.U + left.U
        val b = selectedSet * ways.U + right.U
        paramAssert(!valid(a) || !valid(b) || addresses(a) =/= addresses(b),
          s"param_unique_live_tag__l1_${index}_${left}_$right")
      }
      for (set <- 0 until sets) {
        CoverProperty((allocate || explicitRelease) && selectedSet === set.U,
          s"param_cover_set__l1_${index}_$set")
      }
      CoverProperty(valid(selectedSet * ways.U) &&
        valid(selectedSet * ways.U + 1.U), s"param_cover_two_ways__l1_$index")
      val allocated = RegNext(allocate, false.B)
      val allocatedIndex = RegNext(allocationIndex)
      val allocatedAddress = RegNext((io(index).inputAddr >> 1) << 1)
      val rowsMatchSets = (0 until lines).map(row =>
        !valid(row) || (addressSet(addresses(row)) === (row / ways).U && addresses(row)(0) === 0.U))
      paramAssert((!allocated || requestAddresses(allocatedIndex) === allocatedAddress) &&
        rowsMatchSets.reduce(_ && _), s"param_address_decode__l1_$index")

      val occupied = PopCount(busy)
      paramAssert(occupied <= entries.U, s"param_mshr_capacity__l1_$index")
      // Allocation safety only; this property does not require eventual completion.
      paramAssert(!(allocate || explicitRelease) ||
        (allocationIndex < entries.U && !busy(allocationIndex)),
        s"param_mshr_progress__l1_$index")
      for (left <- 0 until entries; right <- left + 1 until entries) {
        paramAssert(states(left) === 0.U || states(right) === 0.U ||
          requestAddresses(left) =/= requestAddresses(right),
          s"param_mshr_unique__l1_${index}_${left}_$right")
      }
      CoverProperty(occupied >= 2.U, s"param_cover_two_mshrs__l1_$index")

      val aValid = BoringUtils.bore(m.out.a.valid)
      val aReady = BoringUtils.bore(m.out.a.ready)
      val aBits = BoringUtils.bore(m.out.a.bits)
      val acquire = aValid && (aBits.opcode === TLMessages.AcquireBlock ||
        aBits.opcode === TLMessages.AcquirePerm)
      paramAssert(!acquire || aBits.address(0) === 0.U, s"param_block_boundary__l1_$index")
      paramAssert(!acquire || aBits.size === 1.U, s"param_block_size__l1_$index")
      paramAssert(!acquire || aBits.mask === 1.U, s"param_beat_shape__l1_$index")
      val aStalled = RegNext(aValid && !aReady, false.B)
      val aPrevious = RegNext(aBits.asUInt)
      paramAssert(!aStalled || (aValid && aBits.asUInt === aPrevious),
        s"param_beat_stable__l1_$index")
      val cValid = BoringUtils.bore(m.out.c.valid)
      val cReady = BoringUtils.bore(m.out.c.ready)
      val cBits = BoringUtils.bore(m.out.c.bits)
      val cStalled = RegNext(cValid && !cReady, false.B)
      val cPrevious = RegNext(cBits.asUInt)
      paramAssert(!cStalled || (cValid && cBits.asUInt === cPrevious),
        s"param_beat_stable__l1_${index}_c")
      paramAssert(!cValid || cBits.size <= 1.U, s"param_beat_shape__l1_${index}_c")
      val dValid = BoringUtils.bore(m.out.d.valid)
      val dReady = BoringUtils.bore(m.out.d.ready)
      val dBits = BoringUtils.bore(m.out.d.bits)
      checkLink(acquire && aReady, aBits, dValid && dReady, dBits, entries, s"l1_$index")
      observed.aFire := aValid && aReady
      observed.aOpcode := aBits.opcode
      observed.aSource := aBits.source
      observed.aAddress := aBits.address
      observed.dFire := dValid && dReady
      observed.dOpcode := dBits.opcode
      observed.dSource := dBits.source
      val dStalled = RegNext(dValid && !dReady, false.B)
      val dPrevious = RegNext(dBits.asUInt)
      paramAssert(!dStalled || (dValid && dBits.asUInt === dPrevious),
        s"param_beat_stable__l1_${index}_d")
      paramAssert(!dValid || dBits.size <= 1.U, s"param_beat_shape__l1_${index}_d")
    }
    messageGenerators.zipWithIndex.foreach { case (generator, i) => checkGenerator(generator, i) }

    coupledL2.zipWithIndex.foreach { case (l2, i) =>
      checkSlice(l2.module.slices.head.asInstanceOf[L2Slice], "l2", i,
        tuning.l2Ways, tuning.l2Sets, tuning.l2Mshrs)
    }

    val l3Slice = l3.module.slices.head
    val l3Sync = l3Slice.directorySync.get
    val l3Tags = BoringUtils.bore(l3Sync.io.selfTagArray)
    val l3States = BoringUtils.bore(l3Sync.io.selfDirArray)
    val l3TagWrite = BoringUtils.bore(l3Sync.io.selfTagW)
    val l3InA = l3Slice.sinkA.io.a
    val l3InValid = BoringUtils.bore(l3InA.valid)
    val l3InReady = BoringUtils.bore(l3InA.ready)
    val l3Address = BoringUtils.bore(l3InA.bits.address)
    val l3Set = l3Address(log2Ceil(tuning.l3Sets), 1)
    // A valid L3 tag write must select a configured way.
    paramAssert(!l3TagWrite.valid || l3TagWrite.bits.way < tuning.l3Ways.U,
      "param_way_index__l3")
    val l3OldTags = RegNext(l3Tags(l3TagWrite.bits.set))
    val l3Wrote = RegNext(l3TagWrite.valid, false.B)
    val l3WrittenSet = RegNext(l3TagWrite.bits.set)
    val l3WrittenWay = RegNext(l3TagWrite.bits.way)
    // A tag write must preserve the other ways in its set.
    for (way <- 0 until tuning.l3Ways) {
      paramAssert(!l3Wrote || l3WrittenWay === way.U ||
        l3Tags(l3WrittenSet)(way) === l3OldTags(way),
        s"param_way_isolation__l3_$way")
    }
    // Directory metadata and tags have separate write arbiters. A live tag may
    // temporarily be stale until a correcting tag write commits. Check every set.
    val directoryRead = l3Slice.directory.io.read
    val dirFire = BoringUtils.bore(directoryRead.valid) && BoringUtils.bore(directoryRead.ready)
    val dirReadSet = BoringUtils.bore(directoryRead.bits.set)
    for (left <- 0 until tuning.l3Ways; right <- left + 1 until tuning.l3Ways) {
      val uniqueOrRepairing = (0 until tuning.l3Sets).map { set =>
        val duplicate = l3States(set)(left).state =/= 0.U && l3States(set)(right).state =/= 0.U &&
          l3Tags(set)(left) === l3Tags(set)(right)
        val fixing = l3TagWrite.valid && l3TagWrite.bits.set === set.U &&
          (l3TagWrite.bits.way === left.U || l3TagWrite.bits.way === right.U) &&
          l3TagWrite.bits.tag =/= l3Tags(set)(left)
        !duplicate || (fixing && !(dirFire && dirReadSet === set.U))
      }
      paramAssert(uniqueOrRepairing.reduce(_ && _), s"param_unique_live_tag__l3_${left}_$right")
    }
    // Cover an accepted A request for every L3 set.
    for (set <- 0 until tuning.l3Sets) {
      CoverProperty(l3InValid && l3InReady && l3Set === set.U,
        s"param_cover_set__l3_$set")
    }
    // Cover ways 0 and 1 being live in the observed set.
    CoverProperty(l3States(l3Set)(0).state =/= 0.U &&
      l3States(l3Set)(1).state =/= 0.U, "param_cover_two_ways__l3")
    val l3Alloc = l3Slice.sinkA.io.alloc
    val l3AllocSet = BoringUtils.bore(l3Alloc.bits.set)
    val l3AllocTag = BoringUtils.bore(l3Alloc.bits.tag)
    val l3AllocOff = BoringUtils.bore(l3Alloc.bits.off)
    // On an L3 A handshake, allocation set/tag/offset must match the address.
    paramAssert(!l3InValid || !l3InReady ||
      (l3AllocSet === l3Set &&
       l3AllocTag === (l3Address >> (log2Ceil(tuning.l3Sets) + 1)).asUInt &&
       l3AllocOff === l3Address(0)), "param_address_decode__l3")
    val l3Slots = (0 until tuning.l3Mshrs).map { i =>
      (BoringUtils.bore(l3Slice.ms(i).io.status.valid),
       BoringUtils.bore(l3Slice.ms(i).io.status.bits.set),
       BoringUtils.bore(l3Slice.ms(i).io.status.bits.tag))
    }
    val l3Occupied = PopCount(l3Slots.map(_._1))
    // The observed ordinary MSHR occupancy must fit the configured count.
    paramAssert(l3Occupied <= tuning.l3Mshrs.U, "param_mshr_capacity__l3")
    // Two valid MSHRs must not track the same set/tag.
    for (left <- 0 until tuning.l3Mshrs; right <- left + 1 until tuning.l3Mshrs) {
      val (validA, setA, tagA) = l3Slots(left)
      val (validB, setB, tagB) = l3Slots(right)
      paramAssert(!(validA && validB && setA === setB && tagA === tagB),
        s"param_mshr_unique__l3_${left}_$right")
    }
    val l3Allocations = (0 until tuning.l3Mshrs).map(i =>
      BoringUtils.bore(l3Slice.mshrAlloc.io.alloc(i).valid))
    val arbA = l3Slice.mshrAlloc.io.a_req
    val contender = BoringUtils.bore(arbA.valid) && !BoringUtils.bore(arbA.ready)
    val contSet = BoringUtils.bore(arbA.bits.set)
    val contTag = BoringUtils.bore(arbA.bits.tag)
    val probe = l3Slice.io.in.b
    val probeFire = BoringUtils.bore(probe.valid) && BoringUtils.bore(probe.ready) &&
      BoringUtils.bore(probe.bits.opcode) === TLMessages.Probe
    val probeAddress = BoringUtils.bore(probe.bits.address)
    val jointEvents = (0 until tuning.l3Mshrs).map { i =>
      val (live, set, tag) = l3Slots(i)
      val port = l3Slice.ms(i).io
      val release = BoringUtils.bore(port.status.bits.will_free)
      checkSlot(live, set, tag, l3Allocations(i), BoringUtils.bore(port.alloc.bits.set),
        BoringUtils.bore(port.alloc.bits.tag), release, s"l3_$i")
      // All three events must occur within one uninterrupted lifetime of this slot.
      val inputs = Seq(l3Occupied >= 2.U, contender && contSet === set && contTag =/= tag,
        probeFire && (probeAddress >> 1) === Cat(tag, set))
      val observations = inputs.map { event =>
        val seen = RegInit(false.B)
        when(!live || release) { seen := false.B }.elsewhen(event) { seen := true.B }
        seen || event
      }
      live && observations.reduce(_ && _)
    }
    paramAssert(l3Occupied < tuning.l3Mshrs.U || !BoringUtils.bore(arbA.ready),
      "param_a_backpressure__l3")
    CoverProperty(jointEvents.reduce(_ || _), "param_cover_concurrent_set_probe__l3")

    // An MSHR allocation needs free capacity; eventual completion is not checked.
    paramAssert(!l3Allocations.reduce(_ || _) || l3Occupied < tuning.l3Mshrs.U,
      "param_mshr_progress__l3")
    // Cover at least two ordinary L3 MSHRs being valid together.
    CoverProperty(l3Occupied >= 2.U, "param_cover_two_mshrs__l3")

    val l3OutA = l3Slice.io.out.a
    val l3OutValid = BoringUtils.bore(l3OutA.valid)
    val l3OutReady = BoringUtils.bore(l3OutA.ready)
    val l3OutBits = BoringUtils.bore(l3OutA.bits)
    val l3BlockRequest = l3OutValid &&
      (l3OutBits.opcode === TLMessages.AcquireBlock ||
       l3OutBits.opcode === TLMessages.AcquirePerm)
    // A valid AcquireBlock/AcquirePerm must be aligned to a two-byte block.
    paramAssert(!l3BlockRequest || l3OutBits.address(0) === 0.U,
      "param_block_boundary__l3")
    // Block Acquires use size=1, a two-byte transfer.
    paramAssert(!l3BlockRequest || l3OutBits.size === 1.U,
      "param_block_size__l3")
    // Block Acquires use mask=1 on the one-byte beat.
    paramAssert(!l3BlockRequest || l3OutBits.mask === 1.U,
      "param_beat_shape__l3")
    val l3OutStalled = RegNext(l3OutValid && !l3OutReady, false.B)
    val l3OutPrevious = RegNext(l3OutBits.asUInt)
    // Keep A valid and its payload stable after a stalled cycle.
    paramAssert(!l3OutStalled ||
      (l3OutValid && l3OutBits.asUInt === l3OutPrevious),
      "param_beat_stable__l3")
    val l3CValid = BoringUtils.bore(l3Slice.io.out.c.valid)
    val l3CReady = BoringUtils.bore(l3Slice.io.out.c.ready)
    val l3CBits = BoringUtils.bore(l3Slice.io.out.c.bits)
    val l3CStalled = RegNext(l3CValid && !l3CReady, false.B)
    val l3CPrevious = RegNext(l3CBits.asUInt)
    // Keep C valid and its payload stable after a stalled cycle.
    paramAssert(!l3CStalled || (l3CValid && l3CBits.asUInt === l3CPrevious),
      "param_beat_stable__l3_c")
    // Valid C messages must transfer at most two bytes.
    paramAssert(!l3CValid || l3CBits.size <= 1.U, "param_beat_shape__l3_c")
    // Observe the cache's D producer, before the environment's TLDelayer.
    val l3DValid = BoringUtils.bore(l3Slice.io.in.d.valid)
    val l3DReady = BoringUtils.bore(l3Slice.io.in.d.ready)
    val l3DBits = BoringUtils.bore(l3Slice.io.in.d.bits)
    val l3DStalled = RegNext(l3DValid && !l3DReady, false.B)
    val l3DPrevious = RegNext(l3DBits.asUInt)
    // Keep D valid and its payload stable after a stalled cycle.
    paramAssert(!l3DStalled || (l3DValid && l3DBits.asUInt === l3DPrevious),
      "param_beat_stable__l3_d")
    // Valid D messages must transfer at most two bytes.
    paramAssert(!l3DValid || l3DBits.size <= 1.U, "param_beat_shape__l3_d")

    val sourceA = l3.module.slices.head.sourceA
    val putValid = BoringUtils.bore(sourceA.io.a.valid)
    val putReady = BoringUtils.bore(sourceA.io.a.ready)
    val putBits = BoringUtils.bore(sourceA.io.a.bits)
    val assembled = BoringUtils.bore(sourceA.s1_pb_latch)
    val isPut = putValid && putBits.opcode === TLMessages.PutFullData
    // A valid PutFullData must match the assembly buffer data and mask.
    paramAssert(!isPut || (putBits.data === assembled.data &&
      putBits.mask === assembled.mask), "param_block_assembly__l3")
    val firstPut = RegInit(false.B)
    val firstAddress = Reg(UInt(putBits.address.getWidth.W))
    val firstSource = Reg(UInt(putBits.source.getWidth.W))
    when(isPut && putReady && putBits.size === 1.U) {
      when(!firstPut) {
        firstPut := true.B
        firstAddress := putBits.address
        firstSource := putBits.source
      }.otherwise {
        firstPut := false.B
      }
    }
    // After the first beat, the next accepted PutFullData keeps its address and source.
    paramAssert(!isPut || !putReady || !firstPut ||
      (putBits.address === firstAddress && putBits.source === firstSource),
      "param_block_assembly__l3_pair")

    // Watch one byte address chosen by the first masked-in write; this is a single-address monitor.
    val ramA = ram.module.in.a
    val ramD = ram.module.in.d
    val ramAValid = BoringUtils.bore(ramA.valid)
    val ramAReady = BoringUtils.bore(ramA.ready)
    val ramABits = BoringUtils.bore(ramA.bits)
    val ramDValid = BoringUtils.bore(ramD.valid)
    val ramDReady = BoringUtils.bore(ramD.ready)
    val ramDBits = BoringUtils.bore(ramD.bits)
    val write = ramAValid && ramAReady &&
      (ramABits.opcode === TLMessages.PutFullData ||
       ramABits.opcode === TLMessages.PutPartialData)
    val read = ramAValid && ramAReady && ramABits.opcode === TLMessages.Get
    val known = RegInit(false.B)
    val watchedAddress = Reg(UInt(ramABits.address.getWidth.W))
    val watchedData = Reg(UInt(8.W))
    when(write && !known && ramABits.mask(0)) {
      known := true.B
      watchedAddress := ramABits.address
      watchedData := ramABits.data
    }.elsewhen(write && known && ramABits.address === watchedAddress && ramABits.mask(0)) {
      watchedData := ramABits.data
    }
    val pending = RegInit(false.B)
    val pendingSource = Reg(UInt(ramABits.source.getWidth.W))
    val expectedData = Reg(UInt(8.W))
    val maskedWrite = RegInit(false.B)
    val pendingMaskedWrite = Reg(Bool())
    when(write && known && ramABits.address === watchedAddress) {
      maskedWrite := !ramABits.mask(0)
    }
    when(read && known && ramABits.address === watchedAddress && !pending) {
      pending := true.B
      pendingSource := ramABits.source
      expectedData := watchedData
      pendingMaskedWrite := maskedWrite
    }
    val matchedRead = pending && ramDValid && ramDReady &&
      ramDBits.source === pendingSource && ramDBits.opcode === TLMessages.AccessAckData
    when(matchedRead) { pending := false.B }
    // A source-matched read response must return the byte saved at request acceptance.
    paramAssert(!matchedRead || ramDBits.data === expectedData, "param_ram_data__readback")
    // A preceding mask=0 write to the watched byte must preserve readback data.
    paramAssert(!matchedRead || !pendingMaskedWrite || ramDBits.data === expectedData,
      "param_ram_lanes__masked_write")
    // Cover a matched response for the watched address; a mask=0 write is not required.
    CoverProperty(matchedRead, "param_cover_ram_readback")
  }
}

object ParamVerifyTop extends App {
  val entries = args.map(_.split("=", 2))
  require(entries.forall(_.length == 2), "expected key=value arguments")
  require(entries.map(_(0)).distinct.length == entries.length, "duplicate parameter")
  val values = entries.map(x => x(0) -> x(1)).toMap
  val keys = Seq("l1.ways", "l1.sets", "l1.blockBytes", "l1.mshrs", "l1.channelBytes",
    "l2.ways", "l2.sets", "l2.blockBytes", "l2.mshrs", "l2.channelBytes",
    "l3.ways", "l3.sets", "l3.blockBytes", "l3.mshrs", "l3.channelBytes", "ram.width")
  require(values.keySet == (keys :+ "output").toSet, "expected complete candidate and output")
  def get(key: String): Int = values(key).toInt
  for (layer <- Seq("l1", "l2", "l3")) {
    require(get(s"$layer.blockBytes") == 2, s"$layer.blockBytes is fixed at 2")
    require(get(s"$layer.channelBytes") == 1, s"$layer.channelBytes is fixed at 1")
  }
  val tuning = TuningParams(
    get("l1.ways"), get("l1.sets"), get("l1.mshrs"),
    get("l2.ways"), get("l2.sets"), get("l2.mshrs"),
    get("l3.ways"), get("l3.sets"), get("l3.mshrs"), get("ram.width")
  )
  val config = baseConfig(1).alterPartial({
    case L2ParamKey => L2Param(clientCaches = Seq(L1Param(aliasBitsOpt = Some(2))))
    case HCCacheParamsKey => HCCacheParameters(echoField = Seq(DirtyField()))
  })
  val top = DisableMonitors(p => LazyModule(new VerifyTop(tuning)(p)))(config)
  val output = new File(values("output"))
  require(output.getName == "VerifyTop.sv", "output must be VerifyTop.sv")
  output.getParentFile.mkdirs()
  val emitted = ChiselStage.emitSystemVerilog(top.module,
    args = Array("--warn-conf", "id=4:s"),
    firtoolOpts = Array("--disable-annotation-unknown"))
  val resources = emitted.indexOf("// ----- 8< ----- FILE \"./ClockGate.sv\"")
  require(resources > 0 && emitted.substring(resources).contains("firrtl_black_box_resource_files.f"),
    "unexpected firtool resource appendix")
  FileRegisters.writeOutputFile(
    output.getParent,
    output.getName,
    emitted.substring(0, resources)
  )
}

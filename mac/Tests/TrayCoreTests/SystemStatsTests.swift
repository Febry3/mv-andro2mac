import Foundation
@testable import TrayCore
import XCTest

final class SystemStatsTests: XCTestCase {
    func testFirstSampleEstablishesABaseline() {
        var accumulator = StatsAccumulator()
        let sample = accumulator.ingest(
            counters(
                uptime: 100,
                cpu: CPUTicks(user: 500, system: 100, idle: 400, nice: 0),
                network: NetworkCounters(received: 10_000, sent: 5_000)
            )
        )

        XCTAssertEqual(sample.cpuUsage, 0)
        XCTAssertEqual(sample.networkInBytesPerSecond, 0)
        XCTAssertEqual(sample.networkOutBytesPerSecond, 0)
        XCTAssertEqual(sample.memoryUsedBytes, 6_000)
        XCTAssertEqual(sample.memoryTotalBytes, 16_000)
    }

    func testSecondSampleComputesCpuAndNetworkRates() {
        var accumulator = StatsAccumulator()
        _ = accumulator.ingest(
            counters(
                uptime: 100,
                cpu: CPUTicks(user: 100, system: 100, idle: 800, nice: 0),
                network: NetworkCounters(received: 1_000, sent: 500)
            )
        )

        let sample = accumulator.ingest(
            counters(
                uptime: 102,
                cpu: CPUTicks(user: 150, system: 150, idle: 1_700, nice: 0),
                network: NetworkCounters(received: 5_000, sent: 2_500)
            )
        )

        // 100 newly busy ticks out of 1_000 total ticks.
        XCTAssertEqual(sample.cpuUsage, 0.1, accuracy: 0.0001)
        // 4_000 received bytes over 2 seconds.
        XCTAssertEqual(sample.networkInBytesPerSecond, 2_000, accuracy: 0.0001)
        XCTAssertEqual(sample.networkOutBytesPerSecond, 1_000, accuracy: 0.0001)
    }

    func testCpuTicksSurviveCounterWrap() {
        var accumulator = StatsAccumulator()
        _ = accumulator.ingest(
            counters(
                uptime: 10,
                cpu: CPUTicks(user: UInt32.max - 9, system: 0, idle: UInt32.max - 9, nice: 0)
            )
        )

        let sample = accumulator.ingest(
            counters(
                uptime: 12,
                cpu: CPUTicks(user: 5, system: 0, idle: 5, nice: 0)
            )
        )

        // 15 busy ticks and 15 idle ticks after wrapping.
        XCTAssertEqual(sample.cpuUsage, 0.5, accuracy: 0.0001)
    }

    func testNetworkCounterResetDoesNotProduceANegativeRate() {
        var accumulator = StatsAccumulator()
        _ = accumulator.ingest(
            counters(uptime: 10, network: NetworkCounters(received: 9_000, sent: 9_000))
        )

        let sample = accumulator.ingest(
            counters(uptime: 12, network: NetworkCounters(received: 1_000, sent: 500))
        )

        XCTAssertEqual(sample.networkInBytesPerSecond, 0)
        XCTAssertEqual(sample.networkOutBytesPerSecond, 0)
    }

    func testMemoryUsedIsClampedToTotal() {
        var accumulator = StatsAccumulator()
        let sample = accumulator.ingest(
            counters(uptime: 1, memoryUsed: 20_000, memoryTotal: 16_000)
        )

        XCTAssertEqual(sample.memoryUsedBytes, 16_000)
        XCTAssertEqual(sample.memoryPercent, 100)
    }

    func testElapsedTimeMustBePositive() {
        var accumulator = StatsAccumulator()
        _ = accumulator.ingest(
            counters(uptime: 100, network: NetworkCounters(received: 1_000, sent: 1_000))
        )

        let sample = accumulator.ingest(
            counters(uptime: 100, network: NetworkCounters(received: 5_000, sent: 5_000))
        )

        XCTAssertEqual(sample.networkInBytesPerSecond, 0)
        XCTAssertEqual(sample.networkOutBytesPerSecond, 0)
    }

    func testFormatting() {
        XCTAssertEqual(StatsFormat.percent(from: 0.234), 23)
        XCTAssertEqual(StatsFormat.percent(from: 1.7), 100)
        XCTAssertEqual(StatsFormat.percent(from: -1), 0)
        XCTAssertEqual(StatsFormat.percent(from: .nan), 0)
        XCTAssertEqual(StatsFormat.bytes(512), "512 B")
        XCTAssertEqual(StatsFormat.bytes(1_536), "1.5 KB")
        XCTAssertEqual(StatsFormat.bytes(6.1 * 1024 * 1024 * 1024), "6.1 GB")
        XCTAssertEqual(StatsFormat.rate(1_536), "1.5 KB/s")
    }

    func testDisplayStrings() {
        let sample = StatsSample(
            cpuUsage: 0.234,
            memoryUsedBytes: 6 * 1024 * 1024 * 1024,
            memoryTotalBytes: 16 * 1024 * 1024 * 1024,
            networkInBytesPerSecond: 1_536,
            networkOutBytesPerSecond: 512,
            diskUsedBytes: 200 * 1024 * 1024 * 1024,
            diskTotalBytes: 500 * 1024 * 1024 * 1024,
            battery: BatteryReading(percentage: 87, isCharging: true, isOnPower: true)
        )

        XCTAssertEqual(sample.menuBarText, "CPU 23% · RAM 38%")
        XCTAssertEqual(sample.cpuSummary, "CPU 23%")
        XCTAssertEqual(sample.memorySummary, "Memory 6.0 GB of 16.0 GB")
        XCTAssertEqual(sample.networkSummary, "Network ↓ 1.5 KB/s  ↑ 512 B/s")
        XCTAssertEqual(sample.diskSummary, "Disk 200.0 GB used of 500.0 GB")
        XCTAssertEqual(sample.batterySummary, "Battery 87% · Charging")
    }

    func testBatteryIsHiddenWhenAbsent() {
        let sample = StatsSample(
            cpuUsage: 0,
            memoryUsedBytes: 0,
            memoryTotalBytes: 0,
            networkInBytesPerSecond: 0,
            networkOutBytesPerSecond: 0,
            diskUsedBytes: 0,
            diskTotalBytes: 0,
            battery: nil
        )

        XCTAssertNil(sample.batterySummary)
    }

    func testLiveSourceReadsThisMachine() {
        let counters = LiveStatsSource().read()

        XCTAssertGreaterThan(counters.memoryTotalBytes, 0)
        XCTAssertLessThanOrEqual(counters.memoryUsedBytes, counters.memoryTotalBytes)
        XCTAssertGreaterThan(counters.diskTotalBytes, 0)
        XCTAssertGreaterThan(counters.uptime, 0)
    }

    private func counters(
        uptime: TimeInterval,
        cpu: CPUTicks = CPUTicks(user: 0, system: 0, idle: 0, nice: 0),
        memoryUsed: UInt64 = 6_000,
        memoryTotal: UInt64 = 16_000,
        network: NetworkCounters = .zero,
        diskUsed: UInt64 = 50_000,
        diskTotal: UInt64 = 100_000,
        battery: BatteryReading? = nil
    ) -> StatsCounters {
        StatsCounters(
            uptime: uptime,
            cpu: cpu,
            memoryUsedBytes: memoryUsed,
            memoryTotalBytes: memoryTotal,
            network: network,
            diskUsedBytes: diskUsed,
            diskTotalBytes: diskTotal,
            battery: battery
        )
    }
}

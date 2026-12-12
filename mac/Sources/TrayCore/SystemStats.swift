import Foundation

/// Cumulative CPU tick counts as reported by `host_statistics`.
public struct CPUTicks: Equatable, Sendable {
    public var user: UInt32
    public var system: UInt32
    public var idle: UInt32
    public var nice: UInt32

    public init(user: UInt32, system: UInt32, idle: UInt32, nice: UInt32) {
        self.user = user
        self.system = system
        self.idle = idle
        self.nice = nice
    }
}

/// Cumulative byte counters for the physical network interfaces.
public struct NetworkCounters: Equatable, Sendable {
    public var received: UInt64
    public var sent: UInt64

    public init(received: UInt64, sent: UInt64) {
        self.received = received
        self.sent = sent
    }

    public static let zero = NetworkCounters(received: 0, sent: 0)
}

public struct BatteryReading: Equatable, Sendable {
    public var percentage: Int
    public var isCharging: Bool
    public var isOnPower: Bool

    public init(percentage: Int, isCharging: Bool, isOnPower: Bool) {
        self.percentage = percentage
        self.isCharging = isCharging
        self.isOnPower = isOnPower
    }
}

/// One raw snapshot of the machine. Rates are derived from consecutive snapshots.
public struct StatsCounters: Equatable, Sendable {
    public var uptime: TimeInterval
    public var cpu: CPUTicks
    public var memoryUsedBytes: UInt64
    public var memoryTotalBytes: UInt64
    public var network: NetworkCounters
    public var diskUsedBytes: UInt64
    public var diskTotalBytes: UInt64
    public var battery: BatteryReading?

    public init(
        uptime: TimeInterval,
        cpu: CPUTicks,
        memoryUsedBytes: UInt64,
        memoryTotalBytes: UInt64,
        network: NetworkCounters,
        diskUsedBytes: UInt64,
        diskTotalBytes: UInt64,
        battery: BatteryReading?
    ) {
        self.uptime = uptime
        self.cpu = cpu
        self.memoryUsedBytes = memoryUsedBytes
        self.memoryTotalBytes = memoryTotalBytes
        self.network = network
        self.diskUsedBytes = diskUsedBytes
        self.diskTotalBytes = diskTotalBytes
        self.battery = battery
    }
}

/// A display-ready reading. CPU usage and network rates are computed from the
/// difference between two raw snapshots.
public struct StatsSample: Equatable, Sendable {
    public var cpuUsage: Double
    public var memoryUsedBytes: UInt64
    public var memoryTotalBytes: UInt64
    public var networkInBytesPerSecond: Double
    public var networkOutBytesPerSecond: Double
    public var diskUsedBytes: UInt64
    public var diskTotalBytes: UInt64
    public var battery: BatteryReading?

    public init(
        cpuUsage: Double,
        memoryUsedBytes: UInt64,
        memoryTotalBytes: UInt64,
        networkInBytesPerSecond: Double,
        networkOutBytesPerSecond: Double,
        diskUsedBytes: UInt64,
        diskTotalBytes: UInt64,
        battery: BatteryReading?
    ) {
        self.cpuUsage = cpuUsage
        self.memoryUsedBytes = memoryUsedBytes
        self.memoryTotalBytes = memoryTotalBytes
        self.networkInBytesPerSecond = networkInBytesPerSecond
        self.networkOutBytesPerSecond = networkOutBytesPerSecond
        self.diskUsedBytes = diskUsedBytes
        self.diskTotalBytes = diskTotalBytes
        self.battery = battery
    }

    public var cpuPercent: Int {
        StatsFormat.percent(from: cpuUsage)
    }

    public var memoryPercent: Int {
        StatsFormat.percent(used: memoryUsedBytes, total: memoryTotalBytes)
    }

    public var diskPercent: Int {
        StatsFormat.percent(used: diskUsedBytes, total: diskTotalBytes)
    }

    public var memoryUsedText: String {
        StatsFormat.bytes(Double(memoryUsedBytes))
    }

    public var memoryTotalText: String {
        StatsFormat.bytes(Double(memoryTotalBytes))
    }

    public var networkInText: String {
        StatsFormat.rate(networkInBytesPerSecond)
    }

    public var networkOutText: String {
        StatsFormat.rate(networkOutBytesPerSecond)
    }

    public var diskUsedText: String {
        StatsFormat.bytes(Double(diskUsedBytes))
    }

    public var diskTotalText: String {
        StatsFormat.bytes(Double(diskTotalBytes))
    }

    public var menuBarText: String {
        "CPU \(cpuPercent)% · RAM \(memoryPercent)%"
    }

    public var menuBarAccessibilityLabel: String {
        "CPU \(cpuPercent) percent, memory \(memoryPercent) percent"
    }

    public var cpuSummary: String {
        "CPU \(cpuPercent)%"
    }

    public var memorySummary: String {
        "Memory \(memoryUsedText) of \(memoryTotalText)"
    }

    public var networkSummary: String {
        "Network ↓ \(networkInText)  ↑ \(networkOutText)"
    }

    public var diskSummary: String {
        "Disk \(diskUsedText) used of \(diskTotalText)"
    }

    public var batterySummary: String? {
        guard let battery else { return nil }
        if battery.isCharging {
            return "Battery \(battery.percentage)% · Charging"
        }
        if battery.isOnPower {
            return "Battery \(battery.percentage)% · Plugged in"
        }
        return "Battery \(battery.percentage)%"
    }
}

/// Turns raw snapshots into one sample per call. The first call establishes a
/// baseline, so CPU and network read as zero; later calls are time-normalised.
public struct StatsAccumulator {
    private var previous: StatsCounters?

    public init() {}

    public mutating func ingest(_ current: StatsCounters) -> StatsSample {
        let previous = self.previous
        self.previous = current

        let elapsed = previous.map { current.uptime - $0.uptime } ?? 0
        let cpuUsage = previous
            .flatMap { StatsMath.cpuUsage(previous: $0.cpu, current: current.cpu) } ?? 0

        var inbound = 0.0
        var outbound = 0.0
        if let previous, elapsed > 0 {
            inbound = StatsMath.rate(
                current: current.network.received,
                previous: previous.network.received,
                elapsed: elapsed
            )
            outbound = StatsMath.rate(
                current: current.network.sent,
                previous: previous.network.sent,
                elapsed: elapsed
            )
        }

        let total = current.memoryTotalBytes
        let used = total > 0 ? min(current.memoryUsedBytes, total) : current.memoryUsedBytes

        return StatsSample(
            cpuUsage: cpuUsage,
            memoryUsedBytes: used,
            memoryTotalBytes: total,
            networkInBytesPerSecond: inbound,
            networkOutBytesPerSecond: outbound,
            diskUsedBytes: current.diskUsedBytes,
            diskTotalBytes: current.diskTotalBytes,
            battery: current.battery
        )
    }
}

enum StatsMath {
    static func cpuUsage(previous: CPUTicks, current: CPUTicks) -> Double? {
        // Tick counters are 32-bit and wrap; wrapping subtraction keeps a delta
        // meaningful across the boundary.
        let user = UInt64(current.user &- previous.user)
        let system = UInt64(current.system &- previous.system)
        let nice = UInt64(current.nice &- previous.nice)
        let idle = UInt64(current.idle &- previous.idle)

        let busy = user + system + nice
        let total = busy + idle
        guard total > 0 else { return nil }
        return min(1, max(0, Double(busy) / Double(total)))
    }

    static func rate(current: UInt64, previous: UInt64, elapsed: TimeInterval) -> Double {
        guard elapsed > 0, current >= previous else { return 0 }
        return Double(current - previous) / elapsed
    }
}

enum StatsFormat {
    private static let units = ["B", "KB", "MB", "GB", "TB"]

    static func percent(from fraction: Double) -> Int {
        guard fraction.isFinite else { return 0 }
        return Int((min(max(fraction, 0), 1) * 100).rounded())
    }

    static func percent(used: UInt64, total: UInt64) -> Int {
        guard total > 0 else { return 0 }
        return percent(from: Double(used) / Double(total))
    }

    static func bytes(_ value: Double) -> String {
        var value = max(0, value)
        var index = 0
        while value >= 1024, index < units.count - 1 {
            value /= 1024
            index += 1
        }
        if index == 0 {
            return "\(Int(value.rounded())) B"
        }
        return String(
            format: "%.1f %@",
            locale: Locale(identifier: "en_US_POSIX"),
            value,
            units[index]
        )
    }

    static func rate(_ bytesPerSecond: Double) -> String {
        bytes(bytesPerSecond) + "/s"
    }
}

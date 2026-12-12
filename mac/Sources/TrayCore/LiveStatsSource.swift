import Darwin
import Foundation
import IOKit.ps

public protocol StatsSource {
    func read() -> StatsCounters
}

/// Reads the same system sources the macOS menu-bar monitors use. Only
/// sandbox-safe APIs are used: Mach host statistics, route-table counters,
/// volume attributes and the power-source API.
public struct LiveStatsSource: StatsSource {
    public init() {}

    public func read() -> StatsCounters {
        let memory = readMemory()
        let disk = readDisk()
        return StatsCounters(
            uptime: ProcessInfo.processInfo.systemUptime,
            cpu: readCPUTicks(),
            memoryUsedBytes: memory.used,
            memoryTotalBytes: memory.total,
            network: readNetworkCounters(),
            diskUsedBytes: disk.used,
            diskTotalBytes: disk.total,
            battery: readBattery()
        )
    }

    private func readCPUTicks() -> CPUTicks {
        var info = host_cpu_load_info()
        var count = mach_msg_type_number_t(
            MemoryLayout<host_cpu_load_info_data_t>.size / MemoryLayout<integer_t>.size
        )
        let result: kern_return_t = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                host_statistics(mach_host_self(), HOST_CPU_LOAD_INFO, $0, &count)
            }
        }
        guard result == KERN_SUCCESS else {
            return CPUTicks(user: 0, system: 0, idle: 0, nice: 0)
        }

        let ticks = info.cpu_ticks
        return CPUTicks(user: ticks.0, system: ticks.1, idle: ticks.2, nice: ticks.3)
    }

    private func readMemory() -> (used: UInt64, total: UInt64) {
        let total = ProcessInfo.processInfo.physicalMemory

        var stats = vm_statistics64()
        var count = mach_msg_type_number_t(
            MemoryLayout<vm_statistics64_data_t>.size / MemoryLayout<integer_t>.size
        )
        let result: kern_return_t = withUnsafeMutablePointer(to: &stats) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                host_statistics64(mach_host_self(), HOST_VM_INFO64, $0, &count)
            }
        }
        guard result == KERN_SUCCESS else {
            return (0, total)
        }

        // Mirrors the "memory used" calculation menu-bar monitors show:
        // active + inactive + speculative + wired + compressed, minus pages
        // that are reclaimable or file-backed.
        let pageSize = Double(vm_page_size)
        let active = Double(stats.active_count) * pageSize
        let inactive = Double(stats.inactive_count) * pageSize
        let speculative = Double(stats.speculative_count) * pageSize
        let wired = Double(stats.wire_count) * pageSize
        let compressed = Double(stats.compressor_page_count) * pageSize
        let purgeable = Double(stats.purgeable_count) * pageSize
        let external = Double(stats.external_page_count) * pageSize

        let used = max(0, active + inactive + speculative + wired + compressed - purgeable - external)
        return (min(UInt64(used), total), total)
    }

    private func readNetworkCounters() -> NetworkCounters {
        var mib: [Int32] = [CTL_NET, PF_ROUTE, 0, 0, NET_RT_IFLIST2, 0]
        var size: size_t = 0
        guard sysctl(&mib, u_int(mib.count), nil, &size, nil, 0) == 0, size > 0 else {
            return .zero
        }

        var buffer = [UInt8](repeating: 0, count: size)
        guard sysctl(&mib, u_int(mib.count), &buffer, &size, nil, 0) == 0 else {
            return .zero
        }

        var received: UInt64 = 0
        var sent: UInt64 = 0

        buffer.withUnsafeBytes { raw in
            var offset = 0
            while offset + MemoryLayout<if_msghdr>.size <= size {
                let header = raw.loadUnaligned(fromByteOffset: offset, as: if_msghdr.self)
                let length = Int(header.ifm_msglen)
                guard length > 0, offset + length <= size else { break }

                if Int32(header.ifm_type) == RTM_IFINFO2,
                   length >= MemoryLayout<if_msghdr2>.size {
                    let info = raw.loadUnaligned(fromByteOffset: offset, as: if_msghdr2.self)
                    let flags = Int32(info.ifm_flags)
                    if flags & IFF_UP != 0, flags & IFF_LOOPBACK == 0 {
                        var name = [CChar](repeating: 0, count: Int(IF_NAMESIZE))
                        let resolved = name.withUnsafeMutableBufferPointer { buffer in
                            if_indextoname(UInt32(info.ifm_index), buffer.baseAddress)
                        }
                        if resolved != nil,
                           isCountedInterface(String(cString: name)) {
                            received &+= UInt64(info.ifm_data.ifi_ibytes)
                            sent &+= UInt64(info.ifm_data.ifi_obytes)
                        }
                    }
                }

                offset += length
            }
        }

        return NetworkCounters(received: received, sent: sent)
    }

    /// Count only physical interfaces. VPN tunnels carry the same packets as
    /// their parent interface, so counting them would double the throughput.
    private func isCountedInterface(_ name: String) -> Bool {
        name.hasPrefix("en") || name.hasPrefix("pdp_ip") || name.hasPrefix("wwan")
    }

    private func readDisk() -> (used: UInt64, total: UInt64) {
        let url = URL(fileURLWithPath: NSHomeDirectory())
        let keys: Set<URLResourceKey> = [
            .volumeTotalCapacityKey,
            .volumeAvailableCapacityForImportantUsageKey,
            .volumeAvailableCapacityKey,
        ]
        guard let values = try? url.resourceValues(forKeys: keys),
              let total = values.volumeTotalCapacity, total > 0 else {
            return (0, 0)
        }

        let free: Int64
        if let important = values.volumeAvailableCapacityForImportantUsage {
            free = important
        } else if let available = values.volumeAvailableCapacity {
            free = Int64(available)
        } else {
            free = 0
        }

        let freeBytes = UInt64(max(0, free))
        return (total > freeBytes ? UInt64(total) - freeBytes : 0, UInt64(total))
    }

    private func readBattery() -> BatteryReading? {
        guard let snapshot = IOPSCopyPowerSourcesInfo()?.takeRetainedValue(),
              let sources = IOPSCopyPowerSourcesList(snapshot)?.takeRetainedValue() as? [CFTypeRef]
        else {
            return nil
        }

        for source in sources {
            guard let description = IOPSGetPowerSourceDescription(snapshot, source)?
                .takeUnretainedValue() as? [String: Any] else {
                continue
            }
            if let present = description[kIOPSIsPresentKey as String] as? Bool, present == false {
                continue
            }
            guard let current = description[kIOPSCurrentCapacityKey as String] as? Int,
                  let maximum = description[kIOPSMaxCapacityKey as String] as? Int,
                  maximum > 0 else {
                continue
            }

            let percentage = min(100, max(0, Int((Double(current) / Double(maximum) * 100).rounded())))
            let charging = description[kIOPSIsChargingKey as String] as? Bool ?? false
            let onPower = (description[kIOPSPowerSourceStateKey as String] as? String)
                == (kIOPSACPowerValue as String)
            return BatteryReading(percentage: percentage, isCharging: charging, isOnPower: onPower)
        }

        return nil
    }
}

/// Samples on a background queue and reports each display-ready sample.
public final class SystemStatsSampler {
    public var onSample: ((StatsSample) -> Void)?

    private let queue = DispatchQueue(label: "dev.febry.tray.stats")
    private let interval: TimeInterval
    private let source: StatsSource
    private var timer: DispatchSourceTimer?
    private var accumulator = StatsAccumulator()

    public init(interval: TimeInterval = 2, source: StatsSource = LiveStatsSource()) {
        self.interval = interval
        self.source = source
    }

    public func start() {
        queue.async { [weak self] in
            guard let self, self.timer == nil else { return }

            // Establish a baseline so the first visible sample already has a
            // CPU and network delta to work with.
            _ = self.accumulator.ingest(self.source.read())

            let timer = DispatchSource.makeTimerSource(queue: self.queue)
            timer.schedule(deadline: .now() + self.interval, repeating: self.interval)
            timer.setEventHandler { [weak self] in
                guard let self else { return }
                self.onSample?(self.accumulator.ingest(self.source.read()))
            }
            self.timer = timer
            timer.resume()
        }
    }

    public func stop() {
        queue.async { [weak self] in
            self?.timer?.cancel()
            self?.timer = nil
        }
    }

    deinit {
        timer?.cancel()
    }
}

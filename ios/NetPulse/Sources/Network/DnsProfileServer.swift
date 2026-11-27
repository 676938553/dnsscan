import Foundation
import Network

/// Lightweight local loopback HTTP server serving Apple-native .mobileconfig DNS Configuration Profiles.
/// Enables true one-click system-wide encrypted DNS switching on 100% of self-signed iPhones
/// (no paid $99 Apple Developer NetworkExtension entitlement required, zero VPN icon!).
final class DnsProfileServer {

    private var listener: NWListener?
    private let queue = DispatchQueue(label: "com.netpulse.profileserver")
    private var currentProfileData: Data = Data()
    private var currentFilename: String = "netpulse-dns.mobileconfig"

    func serveProfile(for server: DnsServerConfig) async -> URL? {
        stop()
        let profileData = DnsWireProtocol.generateMobileConfig(for: server)
        currentProfileData = profileData
        currentFilename = "netpulse-\(server.id).mobileconfig"

        return await withCheckedContinuation { continuation in
            let resumeGate = ResumeOnceGate()
            do {
                let params = NWParameters.tcp
                params.requiredLocalEndpoint = NWEndpoint.hostPort(host: .ipv4(.loopback), port: .any)
                let newListener = try NWListener(using: params)
                self.listener = newListener

                newListener.stateUpdateHandler = { [weak self] state in
                    guard let self else { return }
                    switch state {
                    case .ready:
                        if let port = newListener.port?.rawValue, resumeGate.tryAcquire() {
                            let url = URL(string: "http://127.0.0.1:\(port)/\(self.currentFilename)")
                            continuation.resume(returning: url)
                        }
                    case .failed, .cancelled:
                        if resumeGate.tryAcquire() {
                            continuation.resume(returning: nil)
                        }
                    default:
                        break
                    }
                }

                newListener.newConnectionHandler = { [weak self] conn in
                    self?.handleConnection(conn)
                }

                newListener.start(queue: queue)
            } catch {
                if resumeGate.tryAcquire() {
                    continuation.resume(returning: nil)
                }
            }
        }
    }

    private func handleConnection(_ connection: NWConnection) {
        connection.start(queue: queue)
        connection.receive(minimumIncompleteLength: 1, maximumLength: 4096) { [weak self] _, _, _, _ in
            guard let self else {
                connection.cancel()
                return
            }
            let body = self.currentProfileData
            let header = [
                "HTTP/1.1 200 OK",
                "Content-Type: application/x-apple-aspen-config",
                "Content-Disposition: attachment; filename=\"\(self.currentFilename)\"",
                "Content-Length: \(body.count)",
                "Connection: close",
                "",
                ""
            ].joined(separator: "\r\n")

            var payload = Data(header.utf8)
            payload.append(body)

            connection.send(content: payload, completion: .contentProcessed { _ in
                connection.cancel()
            })
        }
    }

    /// Also writes the profile to a temp file for optional AirDrop / Files / Share Sheet export
    func exportProfileTempFile(for server: DnsServerConfig) -> URL? {
        let data = DnsWireProtocol.generateMobileConfig(for: server)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("NetPulse-\(server.id).mobileconfig")
        do {
            try data.write(to: url, options: .atomic)
            return url
        } catch {
            return nil
        }
    }

    func stop() {
        listener?.cancel()
        listener = nil
    }
}

private final class ResumeOnceGate: @unchecked Sendable {
    private let lock = NSLock()
    private var acquired = false
    func tryAcquire() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if acquired { return false }
        acquired = true
        return true
    }
}

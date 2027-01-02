import Combine
import Foundation
import SwiftUI
import UIKit
import UkkeraPos

// Process-wide single owner for IosPosSceneHost wired to the real local setup/Master and paired
// Client publication (E3-032 / E3-033, #436). Enforces a single shared host across iPadOS Split
// View / Stage Manager scenes so opening a second WindowGroup never spawns a competing Master
// Room DB / Keychain / LAN Host instance. UIKit/SwiftUI contribute no navigation history.
final class AppBridge: ObservableObject {
    static let shared = AppBridge()

    let host: IosPosSceneHost
    @Published var isHostingForeground: Bool = false
    @Published var hostingStateName: String = "INACTIVE"
    @Published private(set) var primarySceneId: UUID? = nil

    private enum HostLifecycleState {
        case initial
        case foreground
        case background
    }

    private var activeSceneIds: Set<UUID> = []
    private var scenePhases: [UUID: ScenePhase] = [:]
    private var hostLifecycle: HostLifecycleState = .initial
    private var primaryTransferInFlight: Bool = false

    private static func makeSceneHost() -> IosPosSceneHost {
        #if targetEnvironment(simulator)
        let simQualification =
            ProcessInfo.processInfo.environment["UKKERA_IOS_SIMULATOR_QUALIFICATION_E2E"] == "1" ||
            (Bundle.main.object(forInfoDictionaryKey: "UkkeraSimulatorQualificationE2E") as? Bool) == true
        if simQualification,
           let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first {
            let dir = appSupport.appendingPathComponent("ukkera-simulator-qualification", isDirectory: true)
            if (try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)) != nil {
                return IosPosSceneHost.companion.sharedSimulatorQualification(containerBase: dir.path)
            }
        }
        #endif
        return IosPosSceneHost.companion.sharedProduction()
    }

    private init() {
        let sceneHost = Self.makeSceneHost()
        self.host = sceneHost
        self.isHostingForeground = sceneHost.isHostingForeground
        self.hostingStateName = sceneHost.hostingStateName
        sceneHost.onHostingStateChanged = { [weak self] stateName in
            let hosting = (stateName == "HOSTING_FOREGROUND")
            DispatchQueue.main.async {
                guard let self else { return }
                self.isHostingForeground = hosting
                self.hostingStateName = stateName
                UIApplication.shared.isIdleTimerDisabled = hosting && !self.activeSceneIds.isEmpty
            }
        }
    }

    func registerScene(_ sceneId: UUID) {
        if primarySceneId == nil {
            primarySceneId = sceneId
        }
    }

    func claimPrimaryScene(_ sceneId: UUID) {
        let changed = primarySceneId != sceneId
        if changed {
            // Defer resumeForForeground() until the newly primary scene mounts its
            // NativePosView so an outgoing scene's dismantleUIViewController cannot race
            // and lock/detach the newly claimed primary scene.
            primaryTransferInFlight = true
            primarySceneId = sceneId
            return
        }
        if activeSceneIds.contains(sceneId) {
            if hostLifecycle != .foreground {
                hostLifecycle = .foreground
                host.resumeForForeground()
            }
            UIApplication.shared.isIdleTimerDisabled = isHostingForeground
        }
    }

    func makeViewController() -> UIViewController {
        let vc = host.makeViewController()
        if primaryTransferInFlight {
            primaryTransferInFlight = false
            if let currentPrimary = primarySceneId, activeSceneIds.contains(currentPrimary) {
                hostLifecycle = .foreground
                host.resumeForForeground()
                UIApplication.shared.isIdleTimerDisabled = isHostingForeground
            }
        }
        return vc
    }

    func releaseViewController(retiring: UIViewController) {
        host.releaseViewController(retiring: retiring)
    }

    func unregisterScene(_ sceneId: UUID) {
        activeSceneIds.remove(sceneId)
        scenePhases.removeValue(forKey: sceneId)
        if primarySceneId == sceneId {
            primarySceneId = activeSceneIds.first
        }
        if activeSceneIds.isEmpty {
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }

    func scenePhaseChanged(_ sceneId: UUID, phase: ScenePhase) {
        let previousPhase = scenePhases[sceneId]
        scenePhases[sceneId] = phase
        switch phase {
        case .active:
            activeSceneIds.insert(sceneId)
            if primarySceneId == nil {
                primarySceneId = sceneId
            }
            if primarySceneId == sceneId {
                // Deduplicate overlapping .onAppear, .onChange(of: scenePhase), and
                // UIApplication.didBecomeActiveNotification so resumeForForeground() fires
                // only on actual initial/background -> foreground transitions.
                if hostLifecycle != .foreground {
                    hostLifecycle = .foreground
                    host.resumeForForeground()
                }
                UIApplication.shared.isIdleTimerDisabled = isHostingForeground
            }
        case .background:
            activeSceneIds.remove(sceneId)
            if primarySceneId == sceneId || activeSceneIds.isEmpty {
                UIApplication.shared.isIdleTimerDisabled = false
                if hostLifecycle != .background {
                    hostLifecycle = .background
                    host.pauseForBackground()
                }
            } else if previousPhase != .background {
                host.flushDiagnostics()
            }
        case .inactive:
            // Keep the privacy shield overlay active without locking out the cashier on
            // transient permission prompts, Control Center peeks, or iPad Split View focus shifts.
            UIApplication.shared.isIdleTimerDisabled = false
            if previousPhase != .inactive {
                host.flushDiagnostics()
            }
        @unknown default:
            activeSceneIds.remove(sceneId)
            if primarySceneId == sceneId || activeSceneIds.isEmpty {
                UIApplication.shared.isIdleTimerDisabled = false
                if hostLifecycle != .background {
                    hostLifecycle = .background
                    host.pauseForBackground()
                }
            }
        }
    }

    deinit {
        host.onHostingStateChanged = nil
        DispatchQueue.main.async {
            UIApplication.shared.isIdleTimerDisabled = false
        }
        host.closeAsync()
    }
}

struct NativePosView: UIViewControllerRepresentable {
    let bridge: AppBridge

    final class Coordinator {
        let bridge: AppBridge
        init(_ bridge: AppBridge) { self.bridge = bridge }
    }

    func makeCoordinator() -> Coordinator { Coordinator(bridge) }
    func makeUIViewController(context: Context) -> UIViewController { bridge.makeViewController() }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
    static func dismantleUIViewController(_ uiViewController: UIViewController, coordinator: Coordinator) {
        coordinator.bridge.releaseViewController(retiring: uiViewController)
    }
}

private struct PosSceneView: View {
    @ObservedObject private var bridge = AppBridge.shared
    @State private var sceneId = UUID()
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ZStack {
            // Paint Ukkera light CanvasBg (#F7F9F9) behind all safe areas so iOS never exposes a
            // black UIWindow backdrop above the status bar or below the home indicator.
            Color(red: 0.969, green: 0.976, blue: 0.976).ignoresSafeArea()
            if bridge.primarySceneId == sceneId || bridge.primarySceneId == nil {
                NativePosView(bridge: bridge).ignoresSafeArea()
            } else {
                let isArabic = Locale.preferredLanguages.first?.hasPrefix("ar") == true
                VStack(spacing: 16) {
                    Text("Ukkera POS")
                        .font(.title2.weight(.semibold))
                        .foregroundStyle(Color(red: 0.08, green: 0.24, blue: 0.20))
                    Text(
                        isArabic
                            ? "تطبيق Ukkera POS مفتوح بالفعل في نافذة أخرى على هذا الجهاز."
                            : "Ukkera POS is already active in another window on this device."
                    )
                    .font(.body)
                    .multilineTextAlignment(.center)
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 24)
                    Button(isArabic ? "نقل نقطة البيع إلى هذه النافذة" : "Move POS to This Window") {
                        bridge.claimPrimaryScene(sceneId)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Color(red: 0.08, green: 0.24, blue: 0.20))
                }
                .padding(24)
            }
            if scenePhase != .active {
                Color(red: 0.08, green: 0.24, blue: 0.20).ignoresSafeArea()
                VStack(spacing: 8) {
                    Text("Ukkera POS").foregroundStyle(.white).font(.title2)
                    if bridge.hostingStateName == "LOCKED_BACKGROUND" {
                        let isArabic = Locale.preferredLanguages.first?.hasPrefix("ar") == true
                        Text(isArabic ? "تم إيقاف استضافة الجهاز الرئيسي مؤقتًا في الخلفية" : "Master hosting paused in background")
                            .foregroundStyle(.white.opacity(0.85))
                            .font(.footnote)
                    }
                }
            }
        }
        .preferredColorScheme(.light)
        .onAppear {
            bridge.registerScene(sceneId)
            if scenePhase == .active {
                bridge.scenePhaseChanged(sceneId, phase: .active)
            }
        }
        .onChange(of: scenePhase) { phase in
            bridge.scenePhaseChanged(sceneId, phase: phase)
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
            if bridge.primarySceneId == sceneId {
                bridge.scenePhaseChanged(sceneId, phase: .active)
            }
        }
        .onDisappear {
            bridge.unregisterScene(sceneId)
        }
    }
}

@main
struct UkkeraPosApp: App {
    var body: some Scene {
        WindowGroup { PosSceneView() }
    }
}

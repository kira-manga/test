import Combine
import Foundation
import SwiftUI
import UIKit
import UkkeraPos

// Each scene retains its own IosPosSceneHost wired to the real local setup/Master and paired
// Client publication (E3-032 / E3-033, #436). UIKit/SwiftUI contribute no navigation history.
final class AppBridge: ObservableObject {
    let host: IosPosSceneHost
    @Published var isHostingForeground: Bool = false
    @Published var hostingStateName: String = "INACTIVE"

    private static func makeSceneHost() -> IosPosSceneHost {
        #if targetEnvironment(simulator)
        if ProcessInfo.processInfo.environment["UKKERA_IOS_SIMULATOR_QUALIFICATION_E2E"] == "1",
           let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first {
            let dir = appSupport.appendingPathComponent("ukkera-simulator-qualification", isDirectory: true)
            if (try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)) != nil {
                return IosPosSceneHost.companion.forSimulatorQualification(containerBase: dir.path)
            }
        }
        #endif
        return IosPosSceneHost()
    }

    init() {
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
                UIApplication.shared.isIdleTimerDisabled = hosting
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
    func makeUIViewController(context: Context) -> UIViewController { bridge.host.makeViewController() }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
    static func dismantleUIViewController(_ uiViewController: UIViewController, coordinator: Coordinator) {
        coordinator.bridge.host.releaseViewController(retiring: uiViewController)
    }
}

private struct PosSceneView: View {
    @StateObject private var bridge = AppBridge()
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ZStack {
            // Paint Ukkera light CanvasBg (#F7F9F9) behind all safe areas so iOS never exposes a
            // black UIWindow backdrop above the status bar or below the home indicator.
            Color(red: 0.969, green: 0.976, blue: 0.976).ignoresSafeArea()
            NativePosView(bridge: bridge).ignoresSafeArea()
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
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active:
                bridge.host.resumeForForeground()
                UIApplication.shared.isIdleTimerDisabled = bridge.isHostingForeground
            case .background:
                UIApplication.shared.isIdleTimerDisabled = false
                bridge.host.lockForBackground()
            case .inactive:
                // Keep the privacy shield overlay active without locking out the cashier on
                // transient permission prompts, Control Center peeks, or iPad Split View focus shifts.
                UIApplication.shared.isIdleTimerDisabled = false
                bridge.host.flushDiagnostics()
            @unknown default:
                UIApplication.shared.isIdleTimerDisabled = false
                bridge.host.lockForBackground()
            }
        }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }
}

@main
struct UkkeraPosApp: App {
    var body: some Scene {
        WindowGroup { PosSceneView() }
    }
}

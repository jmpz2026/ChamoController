import SwiftUI

/// El mando.
///
/// Todo va dentro de un ScrollView porque la pantalla de un iPhone SE son 568 puntos de
/// alto: sin scroll, el D-pad y los controles de volumen no caben a la vez.
struct RemoteView: View {

    @ObservedObject var model: RemoteModel
    @State private var showApps = false
    @State private var showKeyboard = false

    private var enabled: Bool { model.isConnected }

    var body: some View {
        VStack(spacing: 0) {
            header

            ScrollView {
                VStack(spacing: 18) {
                    topRow
                    DpadCluster(enabled: enabled) { model.press($0) }
                    transportRow
                    volumeRow
                    shortcutsRow
                    appsRow
                }
                .padding(.vertical, 14)
                .padding(.horizontal, 12)
            }
        }
        .sheet(isPresented: $showApps) { AppsSheet(model: model) }
        .sheet(isPresented: $showKeyboard) {
            KeyboardSheet { text in model.sendText(text) }
        }
    }

    // MARK: - Cabecera

    private var header: some View {
        HStack(spacing: 10) {
            Button {
                model.back()
            } label: {
                Image(systemName: "chevron.left")
            }

            VStack(alignment: .leading, spacing: 1) {
                Text(model.device?.name ?? "TV")
                    .font(.headline)
                    .lineLimit(1)
                Text(statusText)
                    .font(.caption2)
                    .foregroundColor(statusColor)
                    .lineLimit(1)
            }

            Spacer()

            Menu {
                Button("Olvidar esta TV", role: .destructive) { model.forgetCurrent() }
            } label: {
                Image(systemName: "ellipsis.circle")
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(Color.black.opacity(0.25))
    }

    private var statusText: String {
        switch model.connection {
        case .connected:
            if let app = model.tv.currentApp, !app.isEmpty { return "Conectado · \(app)" }
            return "Conectado"
        case let .connecting(attempt):
            return attempt > 1 ? "Reconectando (intento \(attempt))..." : "Conectando..."
        case .disconnected:
            return "Desconectado"
        case .needsPairing:
            return "Hace falta emparejar"
        case let .failed(message):
            return message
        }
    }

    private var statusColor: Color {
        switch model.connection {
        case .connected: return .green
        case .failed: return .red
        default: return .secondary
        }
    }

    // MARK: - Bloques

    private var topRow: some View {
        HStack(spacing: 10) {
            RemoteButton(icon: "power", enabled: enabled, tint: .red) { model.powerOff() }
            RemoteButton(
                icon: "bolt.fill",
                enabled: model.device?.canWakeOnLan == true,
                tint: .green
            ) { model.powerOn() }
            RemoteButton(icon: "arrow.uturn.backward", enabled: enabled) { model.press(.back) }
            RemoteButton(icon: "house", enabled: enabled) { model.press(.home) }
            RemoteButton(icon: "line.3.horizontal", enabled: enabled) { model.press(.menu) }
        }
    }

    private var transportRow: some View {
        HStack(spacing: 10) {
            RemoteButton(icon: "backward.end", enabled: enabled) { model.press(.mediaPrevious) }
            RemoteButton(icon: "backward", enabled: enabled) { model.press(.mediaRewind) }
            RemoteButton(icon: "playpause", enabled: enabled) { model.press(.mediaPlayPause) }
            RemoteButton(icon: "forward", enabled: enabled) { model.press(.mediaFastForward) }
            RemoteButton(icon: "forward.end", enabled: enabled) { model.press(.mediaNext) }
        }
    }

    private var volumeRow: some View {
        HStack(spacing: 12) {
            VStack(spacing: 8) {
                RemoteButton(icon: "plus", enabled: enabled) { model.volume(1) }
                Text("VOL").font(.caption2).foregroundColor(.secondary)
                RemoteButton(icon: "minus", enabled: enabled) { model.volume(-1) }
            }

            VStack(spacing: 8) {
                RemoteButton(
                    icon: model.tv.volume?.muted == true ? "speaker.slash.fill" : "speaker.slash",
                    enabled: enabled
                ) { model.mute() }

                if let volume = model.tv.volume, volume.max > 0 {
                    Text("\(volume.level)/\(volume.max)")
                        .font(.caption2)
                        .foregroundColor(.secondary)
                } else {
                    Text("MUTE").font(.caption2).foregroundColor(.secondary)
                }

                RemoteButton(icon: "keyboard", enabled: enabled) { showKeyboard = true }
            }

            VStack(spacing: 8) {
                RemoteButton(icon: "chevron.up.square", enabled: enabled) { model.press(.channelUp) }
                Text("CH").font(.caption2).foregroundColor(.secondary)
                RemoteButton(icon: "chevron.down.square", enabled: enabled) { model.press(.channelDown) }
            }
        }
    }

    private var shortcutsRow: some View {
        HStack(spacing: 10) {
            RemoteButton(icon: "magnifyingglass", enabled: enabled) { model.press(.search) }
            RemoteButton(icon: "info.circle", enabled: enabled) { model.press(.info) }
            RemoteButton(icon: "list.bullet.rectangle", enabled: enabled) { model.press(.guide) }
            RemoteButton(icon: "rectangle.connected.to.line.below", enabled: enabled) {
                model.press(.inputSource)
            }
            RemoteButton(icon: "gearshape", enabled: enabled) { model.press(.settings) }
        }
    }

    private var appsRow: some View {
        VStack(spacing: 10) {
            HStack {
                Text("Apps").font(.subheadline.bold())
                Spacer()
                Button("Editar") { showApps = true }.font(.subheadline)
            }

            if model.favoriteApps.isEmpty {
                Button {
                    showApps = true
                } label: {
                    Text("Anade tus apps para lanzarlas desde aqui")
                        .font(.footnote)
                        .foregroundColor(.secondary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 18)
                        .background(Color.secondary.opacity(0.12))
                        .cornerRadius(12)
                }
            } else {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 4), spacing: 10) {
                    ForEach(model.favoriteApps) { app in
                        Button {
                            model.launch(app)
                        } label: {
                            AppTile(app: app)
                        }
                        .disabled(!enabled)
                        .opacity(enabled ? 1 : 0.4)
                    }
                }
            }
        }
    }
}

/// Cruceta con el OK en el centro. Se dibuja como rejilla 3x3 para que escale sola.
private struct DpadCluster: View {

    let enabled: Bool
    let onKey: (TvKey) -> Void

    var body: some View {
        VStack(spacing: 6) {
            RemoteButton(icon: "chevron.up", enabled: enabled, size: 64) { onKey(.dpadUp) }
            HStack(spacing: 6) {
                RemoteButton(icon: "chevron.left", enabled: enabled, size: 64) { onKey(.dpadLeft) }
                Button {
                    Haptics.tap()
                    onKey(.dpadCenter)
                } label: {
                    Text("OK")
                        .font(.headline)
                        .frame(width: 64, height: 64)
                        .background(Circle().fill(Color.accentColor.opacity(enabled ? 0.9 : 0.3)))
                        .foregroundColor(.white)
                }
                .disabled(!enabled)
                RemoteButton(icon: "chevron.right", enabled: enabled, size: 64) { onKey(.dpadRight) }
            }
            RemoteButton(icon: "chevron.down", enabled: enabled, size: 64) { onKey(.dpadDown) }
        }
        .padding(10)
        .background(Color.secondary.opacity(0.12))
        .cornerRadius(24)
    }
}

/// Boton redondo del mando. Vibra al pulsar porque el usuario mira a la TV, no al movil.
struct RemoteButton: View {

    let icon: String
    var enabled: Bool = true
    var tint: Color = .primary
    var size: CGFloat = 52
    let action: () -> Void

    var body: some View {
        Button {
            Haptics.tap()
            action()
        } label: {
            Image(systemName: icon)
                .font(.system(size: size * 0.36, weight: .medium))
                .frame(width: size, height: size)
                .background(Circle().fill(Color.secondary.opacity(0.18)))
                .foregroundColor(tint)
        }
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.35)
    }
}

struct AppTile: View {

    let app: TvApp

    var body: some View {
        VStack(spacing: 5) {
            RoundedRectangle(cornerRadius: 14)
                .fill(AppCatalog.color(of: app))
                .frame(height: 54)
                .overlay(
                    Text(AppCatalog.initial(of: app))
                        .font(.title3.bold())
                        .foregroundColor(.white)
                )
            Text(app.name)
                .font(.caption2)
                .foregroundColor(.primary)
                .lineLimit(1)
        }
    }
}

enum Haptics {
    static func tap() {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }
}

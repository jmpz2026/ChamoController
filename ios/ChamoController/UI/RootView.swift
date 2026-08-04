import SwiftUI

/// Navegacion de la app: descubrir -> emparejar -> mando.
///
/// El paso al mando depende de tener credencial guardada, no del estado de conexion:
/// los estados de conexion son transitorios y usarlos aqui hacia rebotar la pantalla.
struct RootView: View {

    @StateObject private var model = RemoteModel()

    var body: some View {
        Group {
            if model.device == nil {
                DiscoveryView(model: model)
            } else if !model.hasCredentials {
                PairingView(model: model)
            } else {
                RemoteView(model: model)
            }
        }
        .preferredColorScheme(.dark)
        .alert(
            "Aviso",
            isPresented: Binding(
                get: { model.notice != nil },
                set: { if !$0 { model.notice = nil } }
            ),
            actions: { Button("Vale", role: .cancel) { model.notice = nil } },
            message: { Text(model.notice ?? "") }
        )
    }
}

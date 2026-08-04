import SwiftUI

/// Catalogo de apps: el usuario marca las que quiere en su mando.
struct AppsSheet: View {

    @ObservedObject var model: RemoteModel
    @Environment(\.dismiss) private var dismiss
    @State private var customId = ""

    var body: some View {
        NavigationView {
            List {
                Section("Catalogo") {
                    ForEach(AppCatalog.entries) { entry in
                        let app = TvApp(id: entry.id, name: entry.name)
                        let selected = model.favoriteApps.contains { $0.id == app.id }

                        Button {
                            model.toggleFavorite(app)
                        } label: {
                            HStack(spacing: 12) {
                                RoundedRectangle(cornerRadius: 8)
                                    .fill(entry.color)
                                    .frame(width: 32, height: 32)
                                    .overlay(
                                        Text(String(entry.name.prefix(1)))
                                            .font(.caption.bold())
                                            .foregroundColor(.white)
                                    )
                                Text(entry.name)
                                Spacer()
                                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                    .foregroundColor(selected ? .accentColor : .secondary)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }

                Section {
                    HStack {
                        TextField("com.ejemplo.app", text: $customId)
                            .autocapitalization(.none)
                            .disableAutocorrection(true)
                        Button("Anadir") {
                            let id = customId.trimmingCharacters(in: .whitespaces)
                            guard !id.isEmpty else { return }
                            model.toggleFavorite(TvApp(id: id, name: id))
                            customId = ""
                        }
                        .disabled(customId.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                } header: {
                    Text("Otra app")
                } footer: {
                    Text(
                        "El paquete de la version para TV no es el del movil: YouTube acaba "
                            + "en .tv y Netflix es com.netflix.ninja. Tambien vale un deep link."
                    )
                }
            }
            .navigationTitle("Apps")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Listo") { dismiss() }
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

/// Teclado para escribir en el campo activo de la TV.
///
/// El texto se manda entero al pulsar enviar, no letra a letra: el protocolo espera un
/// batch edit con el valor completo del campo.
struct KeyboardSheet: View {

    let onSend: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @FocusState private var focused: Bool

    var body: some View {
        NavigationView {
            VStack(spacing: 16) {
                TextField("Escribe aqui...", text: $text)
                    .textFieldStyle(.roundedBorder)
                    .focused($focused)
                    .submitLabel(.send)
                    .onSubmit(send)

                Text("Se escribe en el campo que la TV tenga abierto (busqueda, WiFi, etc.).")
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)

                Button("Enviar a la TV", action: send)
                    .buttonStyle(.borderedProminent)
                    .disabled(text.isEmpty)

                Spacer()
            }
            .padding()
            .navigationTitle("Teclado")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Cerrar") { dismiss() }
                }
            }
        }
        .navigationViewStyle(.stack)
        .onAppear { focused = true }
    }

    private func send() {
        guard !text.isEmpty else { return }
        onSend(text)
        dismiss()
    }
}

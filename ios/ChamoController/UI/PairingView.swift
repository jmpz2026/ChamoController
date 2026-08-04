import SwiftUI

/// Emparejamiento: la TV muestra 6 caracteres hexadecimales y el usuario los teclea.
struct PairingView: View {

    @ObservedObject var model: RemoteModel
    @State private var code = ""
    @FocusState private var codeFocused: Bool

    var body: some View {
        VStack(spacing: 20) {
            HStack {
                Button {
                    model.cancelPairing()
                    model.back()
                } label: {
                    Label("TVs", systemImage: "chevron.left")
                }
                Spacer()
            }

            Spacer()

            Image(systemName: "tv")
                .font(.system(size: 52))
                .foregroundColor(.accentColor)

            Text(model.device?.name ?? "TV")
                .font(.title2.bold())
                .multilineTextAlignment(.center)

            if model.pairingInProgress {
                Text("Escribe el codigo de 6 caracteres que aparece en la TV.")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)

                TextField("A1B2C3", text: $code)
                    .textInputAutocapitalization(.characters)
                    .disableAutocorrection(true)
                    .multilineTextAlignment(.center)
                    .font(.system(size: 30, weight: .semibold, design: .monospaced))
                    .padding()
                    .background(Color.secondary.opacity(0.15))
                    .cornerRadius(12)
                    .focused($codeFocused)
                    .onChange(of: code) { value in
                        code = String(value.prefix(pairingCodeLength)).uppercased()
                    }

                Button("Emparejar") {
                    codeFocused = false
                    model.submitCode(code)
                }
                .buttonStyle(.borderedProminent)
                .disabled(code.count != pairingCodeLength)

                Button("Cancelar", role: .cancel) {
                    code = ""
                    model.cancelPairing()
                }
            } else {
                Text(
                    "Esta TV todavia no confia en el iPhone. Al emparejar, la TV mostrara "
                        + "un codigo en pantalla."
                )
                .font(.subheadline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)

                Button("Emparejar") { model.startPairing() }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
            }

            if let error = model.pairingError {
                Text(error)
                    .font(.footnote)
                    .foregroundColor(.red)
                    .multilineTextAlignment(.center)
            }

            Spacer()
        }
        .padding()
    }
}

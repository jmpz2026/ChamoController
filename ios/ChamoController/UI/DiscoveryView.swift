import SwiftUI

/// Lista de TVs encontradas en la red, mas la entrada manual por IP.
struct DiscoveryView: View {

    @ObservedObject var model: RemoteModel
    @State private var manualHost = ""
    @State private var showManualEntry = false

    var body: some View {
        NavigationView {
            List {
                if !model.savedDevices.isEmpty {
                    Section("Recordadas") {
                        ForEach(model.savedDevices) { device in
                            row(device, subtitle: device.host)
                        }
                    }
                }

                Section(header: header) {
                    let discovered = model.discovery.devices.filter { candidate in
                        !model.savedDevices.contains { $0.id == candidate.id }
                    }
                    if discovered.isEmpty {
                        Text(
                            model.discovery.isScanning
                                ? "Buscando TVs en la red..."
                                : "Ninguna TV a la vista. Comprueba que el iPhone esta en la "
                                    + "misma WiFi que la TV, o anadela por IP."
                        )
                        .font(.footnote)
                        .foregroundColor(.secondary)
                    }
                    ForEach(discovered) { device in
                        row(device, subtitle: subtitle(of: device))
                    }
                }

                Section {
                    Button {
                        showManualEntry = true
                    } label: {
                        Label("Anadir por IP", systemImage: "plus.circle")
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("ChamoController")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        model.discovery.start()
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                }
            }
            .alert("Anadir TV por IP", isPresented: $showManualEntry) {
                TextField("192.168.1.50", text: $manualHost)
                    .keyboardType(.decimalPad)
                Button("Cancelar", role: .cancel) { manualHost = "" }
                Button("Anadir") {
                    model.discovery.addManual(host: manualHost)
                    manualHost = ""
                }
            } message: {
                Text("La IP de la TV en tu red local. Suele estar en Ajustes > Red.")
            }
        }
        .navigationViewStyle(.stack)
        .onAppear { model.discovery.start() }
        .onDisappear { model.discovery.stop() }
    }

    private var header: some View {
        HStack {
            Text("En la red")
            if model.discovery.isScanning {
                ProgressView().scaleEffect(0.7)
            }
        }
    }

    private func row(_ device: TvDevice, subtitle: String) -> some View {
        Button {
            model.select(device)
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "tv")
                    .font(.title3)
                    .foregroundColor(.accentColor)
                VStack(alignment: .leading, spacing: 2) {
                    Text(device.name).font(.body)
                    Text(subtitle).font(.caption).foregroundColor(.secondary)
                }
                Spacer()
                Image(systemName: "chevron.right").font(.caption).foregroundColor(.secondary)
            }
        }
        .buttonStyle(.plain)
    }

    private func subtitle(of device: TvDevice) -> String {
        var parts = [device.host]
        if let model = device.model { parts.append(model) }
        if device.discoveredVia == .portProbe { parts.append("puerto 6466 abierto") }
        return parts.joined(separator: " · ")
    }
}

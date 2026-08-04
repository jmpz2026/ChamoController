# ChamoController para iOS

Mando de Android TV / Google TV para iPhone, hablando el mismo *Android TV Remote v2*
que la app de Android de este repositorio. App nativa en Swift + SwiftUI, **sin
dependencias externas**.

Objetivo declarado: **iPhone SE (1ª gen) y iPhone 8 Plus**. El deployment target es
iOS 15.0, que es el tope del SE de 2016 (15.8); el 8 Plus llega a 16.7.

## Estado

| Parte | Estado |
|---|---|
| Modelo, backoff, MAC, Wake-on-LAN, subred | ✅ |
| Protobuf a mano (writer/reader + mensajes del protocolo) | ✅ |
| TLS mutuo con `Network.framework` + pinning SHA-256 | ✅ |
| Identidad de cliente: RSA 2048 + X.509 auto-firmado armado en DER | ✅ |
| Emparejamiento (6467) y sesion de control (6466) | ✅ |
| Descubrimiento mDNS (`NWBrowser`) + sondeo puerto 6466 + IP manual | ✅ |
| UI: descubrimiento, emparejamiento, mando, apps, teclado | ✅ |
| Tests unitarios de la logica pura | ✅ (escritos, sin ejecutar) |

> **Nada de esto se ha compilado ni ejecutado todavía.** Se escribió en Windows, donde
> no hay Xcode ni toolchain de Swift para iOS. Lo primero en un Mac es compilar y
> arreglar lo que el compilador saque; después probar contra una TV real.

## Compilar sin Mac (ruta habitual aquí)

GitHub Actions compila en un runner de macOS y publica una IPA sin firmar como
artefacto; se firma después desde Windows con Sideloadly o AltStore usando un Apple ID
gratuito. Paso a paso en [SIDELOAD.md](SIDELOAD.md).

```
Actions > iOS > Run workflow  ->  artefacto ChamoController-unsigned-ipa
```

El workflow tiene dos jobs: `build` (IPA) y `test` (tests unitarios en simulador).

## Compilar en un Mac

Requiere macOS con Xcode 14 o superior.

```bash
brew install xcodegen      # una vez
cd ios
xcodegen generate          # crea ChamoController.xcodeproj a partir de project.yml
open ChamoController.xcodeproj
```

En Xcode: elegir el target `ChamoController`, poner tu equipo de firma en
*Signing & Capabilities* (con una cuenta gratuita de Apple basta para instalarlo en tu
propio iPhone, caduca a los 7 días), y ejecutar en el dispositivo.

Sin XcodeGen: crear un proyecto iOS de App vacío, borrar los archivos que genera,
arrastrar la carpeta `ChamoController/` entera y usar `App/Info.plist`.

**Tiene que ser un iPhone real, no el simulador**: el simulador no ve la red local por
Bonjour igual que el teléfono, y el Keychain se comporta distinto.

## Permisos

`Info.plist` ya trae lo obligatorio:

- `NSLocalNetworkUsageDescription` — sin esto iOS bloquea la LAN y no aparece ninguna TV.
- `NSBonjourServices` con `_androidtvremote2._tcp` — sin declararlo, `NWBrowser` no
  devuelve nada, y **no da error**: simplemente la lista sale vacía.

iOS pide el permiso de red local la primera vez que se busca. Si el usuario lo deniega,
hay que ir a *Ajustes > ChamoController > Red local*.

## Arquitectura

```
Model/        TvDevice, TvKey, Capability, ConnectionState, TvState, TvCommand
Common/       Backoff, MacExtractor, WakeOnLan (sockets BSD), Subnet
Proto/        ProtoWire (protobuf a mano), PairingMessages, RemoteMessages
Crypto/       Der (constructor/lector), AndroidTvIdentity (RSA + cert + Keychain)
Net/          TlsChannel (TLS mutuo + pinning + framing varint)
Protocol/     PairingSecret, PairingClient, RemoteSession, AndroidTvController
Discovery/    TvDiscovery (mDNS + sondeo de puertos + manual)
Storage/      DeviceRepository, FavoriteAppsStore
UI/           RootView, DiscoveryView, PairingView, RemoteView, AppCatalog
```

### Decisiones que no son obvias

**Protobuf a mano.** El protocolo usa una docena de mensajes contados. Meter
SwiftProtobuf obligaría a ejecutar `protoc` en el build; `Proto/ProtoWire.swift` son
~180 líneas y cubre lo que hace falta, incluida la regla de proto3 de que un submensaje
vacío sí se serializa (su presencia es información) y un escalar por defecto no.

**El certificado se arma byte a byte.** iOS sabe *usar* certificados pero no *emitirlos*:
no hay equivalente de BouncyCastle. `Der.swift` + `AndroidTvIdentity.swift` construyen el
TBSCertificate en DER y lo firman con `SecKeyCreateSignature`.

**La clave privada nunca sale del Keychain.** La versión Android guarda un PKCS#12
cifrado; aquí la clave se genera con `kSecAttrIsPermanent` y solo se maneja por
referencia. Por eso `TvCredentials` guarda una etiqueta y no bytes.

**Identidad para TLS mutuo.** En iOS no existe `SecIdentityCreateWithCertificate` (es
solo macOS): se añaden clave y certificado al Keychain y luego se consulta
`kSecClassIdentity` por etiqueta, que es como iOS forma la identidad.

**En la sesión el cliente es reactivo.** La TV manda `RemoteConfigure` y `RemoteSetActive`
y hay que contestar; los `RemotePingRequest` se responden siempre o la TV corta.

## Qué falta / diferencias con la app Android

- **SSDP no está.** En Android sirve para Roku/Samsung/LG, marcas que esta app iOS no
  soporta todavía. Para Android TV, mDNS + sondeo + IP manual cubren el caso.
- **Iconos de marca de las apps.** La versión Android trae 13 logos vectoriales; aquí
  las apps se dibujan como monograma sobre el color de marca. Portarlos es meter los SVG
  como *Symbol Image* o PDF en un asset catalog.
- **Widget y trackpad**: tampoco están en Android.

## Riesgos conocidos antes de la primera prueba real

1. El certificado auto-firmado tiene que ser aceptable para la TV; si el handshake falla
   con `errSSLPeerBadCert`, mirar el DER generado (`AndroidTvIdentity`) con
   `openssl x509 -inform der -text`.
2. `SecKeyCreateSignature` con `.rsaSignatureMessagePKCS1v15SHA256` produce la firma que
   el `AlgorithmIdentifier` declara (sha256WithRSAEncryption). Si se cambia uno hay que
   cambiar el otro.
3. La resolución de IP por Bonjour se hace abriendo una `NWConnection` al endpoint y
   leyendo `currentPath.remoteEndpoint`; es la vía normal en iOS, pero si la TV tarda,
   el timeout de 5 s puede quedarse corto.

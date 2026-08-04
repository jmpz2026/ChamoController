# ChamoController

Mando universal de smart TV para Android, por red local (WiFi/LAN).

Marca principal: **Android TV / Google TV**, hablando el protocolo *Android TV Remote v2*
—el mismo que usa la app oficial de Google TV—, sin ADB ni modo desarrollador.
La arquitectura es multi-marca: los adapters de Roku, Samsung Tizen y LG webOS entran
detrás de la misma interfaz sin tocar la UI.

## Estado

| Fase | Estado |
|---|---|
| Esqueleto Gradle multi-módulo | ✅ |
| Contratos (`TvController`, `TvCommand`, capacidades) | ✅ |
| Protocolo Android TV (emparejamiento + sesión) | ✅ |
| Descubrimiento en red (mDNS + SSDP + sondeo) | ✅ |
| Persistencia cifrada de credenciales | ✅ |
| Pantallas de emparejamiento y mando | ✅ |
| Adapter Roku | ⬜ |
| Adapter Samsung / LG | ⬜ |
| Trackpad, teclado, apps favoritas, widget | ⬜ |

**57 tests** automáticos, incluidos 5 de extremo a extremo del protocolo contra un
servidor de TV falso con TLS mutuo real.

> Aviso: lo que toca hardware (mDNS, multicast, Keystore, emparejamiento contra una TV
> real) todavía no se ha ejecutado en un teléfono físico.

## Version para iPhone

En [`ios/`](ios/README.md) hay una app nativa de iOS en Swift + SwiftUI que habla el
mismo protocolo, pensada para iPhone SE (1ª gen) y 8 Plus (deployment target iOS 15).
No comparte código con la de Android: las piezas gordas (TLS mutuo, generación del
certificado, protobuf) son API de plataforma en ambos lados, así que compartir salía más
caro que reescribir.

Escrita en Windows y **todavía sin compilar**: hace falta un Mac con Xcode.

## Arquitectura

```
ios/                  App nativa de iPhone (Swift + SwiftUI), sin dependencias
app/                  UI Compose: descubrimiento, emparejamiento, mando
core/model            TvDevice, Brand, Capability, TvKey, ConnectionState
core/common           Backoff exponencial, Wake-on-LAN        (JVM puro)
core/discovery        mDNS, SSDP, sondeo de puertos, permisos (Android)
core/data             Persistencia cifrada con Android Keystore
protocol/api          TvController, TvCommand, credenciales
protocol/androidtv    Android TV Remote v2                    (JVM puro)
```

Los módulos de protocolo son **JVM puro a propósito**: se compilan y se testean sin SDK
de Android ni emulador, contra un servidor de TV falso que habla el protocolo real.

## Protocolo Android TV Remote v2

- Puerto `6467` emparejamiento, `6466` control.
- TLS **mutuo** con certificado de cliente auto-firmado. La app además **fija (pin) la
  huella SHA-256** del certificado de la TV al emparejar y la exige después.
- Framing: protobuf con prefijo de longitud varint.
- El secreto de emparejamiento es SHA-256 sobre módulos y exponentes RSA de ambos
  certificados más el código; los 2 primeros caracteres del código son un checksum que
  se valida en el móvil antes de molestar a la TV.
- En la sesión **el cliente es reactivo**: la TV manda `RemoteConfigure` y
  `RemoteSetActive`, y los `RemotePingRequest` hay que contestarlos o corta.

## Compilar

Requiere JDK 17+ y el Android SDK (API 37, build-tools 37).
El demonio de Gradle se fija a JDK 21 vía `gradle/gradle-daemon-jvm.properties`.

```bash
./gradlew build              # compila todo y pasa los tests
./gradlew :app:assembleDebug # APK de depuración
```

## Permiso de red local

Android 17 (API 37) exige `ACCESS_LOCAL_NETWORK` para cualquier socket hacia la LAN,
mDNS y SSDP. Sin él, TCP da timeout y UDP da EPERM, que es justo lo que se confunde con
"no aparece mi TV". La app lo pide y distingue ese caso en la interfaz.

## Créditos

Las definiciones protobuf del protocolo provienen de
[louis49/androidtv-remote](https://github.com/louis49/androidtv-remote) (MIT).
Ver [NOTICE.md](NOTICE.md).

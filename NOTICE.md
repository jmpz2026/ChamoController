# Avisos de terceros

## Definiciones protobuf del protocolo Android TV Remote v2

Los archivos

- `protocol/androidtv/src/main/proto/pairingmessage.proto`
- `protocol/androidtv/src/main/proto/remotemessage.proto`

provienen del proyecto [louis49/androidtv-remote](https://github.com/louis49/androidtv-remote),
licencia MIT, Copyright (c) 2021 louis49. Son el resultado de ingenieria inversa del
protocolo que usa la app oficial de Google TV; no hay especificacion publica de Google.

Modificaciones aplicadas al vendorizarlos:

1. Eliminadas las entradas `UNRECOGNIZED = -1;` de los enums. Son un artefacto de la
   generacion con protobufjs y chocan con la constante `UNRECOGNIZED` que protobuf-java
   genera automaticamente para enums proto3.
2. Anadidas `option java_package` y `option java_multiple_files = true` para generar
   clases Java con nombres limpios dentro del paquete del modulo.

El contenido de los mensajes, campos y numeros de campo no se ha tocado.

## Referencias de implementacion consultadas

- [tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0),
  la libreria Python que usa Home Assistant. Consultada para el orden de mensajes del
  emparejamiento, el calculo del secreto y el framing varint.

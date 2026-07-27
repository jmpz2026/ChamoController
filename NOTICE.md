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
2. Anadidas `option java_package`, `option java_multiple_files` y `option
   java_outer_classname` para generar clases Java con nombres limpios. El
   `java_outer_classname` es obligatorio en Windows: sin el, protoc genera
   `Pairingmessage.java` y `PairingMessage.java`, que en un sistema de archivos que
   ignora mayusculas son el mismo archivo y uno pisa al otro.
3. Corregidos los mensajes de entrada de texto, que en el proto de origen estaban
   incompletos porque ese proyecto no implementa `send_text`:
   - `RemoteEditInfo` tenia solo `insert = 2`; lleva `insert = 1` y
     `RemoteImeObject text_field_status = 2`.
   - `RemoteImeBatchEdit.edit_info` es `repeated`.
   - Anadido `RemoteImeObject`, que faltaba.
   La version correcta es la de [tronikos/androidtvremote2], que si implementa la
   entrada de texto y es la que usa Home Assistant.

Fuera de esos mensajes de texto, el contenido, campos y numeros de campo no se han
tocado.

## Referencias de implementacion consultadas

- [tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0),
  la libreria Python que usa Home Assistant. Consultada para el orden de mensajes del
  emparejamiento, el calculo del secreto y el framing varint.

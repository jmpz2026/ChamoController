# Instalar en el iPhone desde Windows, sin Mac

La compilación la hace GitHub Actions en un runner de macOS
([`.github/workflows/ios.yml`](../.github/workflows/ios.yml)) y deja una **IPA sin
firmar**. La firma la pones tú desde Windows con tu Apple ID gratuito.

## 1. Sacar la IPA del CI

1. Sube los cambios: la rama no importa, el workflow salta con cualquier cosa bajo `ios/`.
   También se puede lanzar a mano desde *Actions > iOS > Run workflow*.
2. Cuando el job `build` termine en verde, entra en la ejecución y baja el artefacto
   **`ChamoController-unsigned-ipa`**.
3. Descomprime el zip: dentro está `ChamoController-unsigned.ipa`.

Si el job sale en rojo, el log de *Compilar (sin firmar)* trae los errores de Swift.
Ese es el bucle de trabajo: leer error, corregir, volver a subir.

## 2. Firmar e instalar

Con **Sideloadly** (más simple, https://sideloadly.io):

1. Instala iTunes de Apple (el de la web, no el de la Microsoft Store) para que Windows
   reconozca el iPhone.
2. Conecta el iPhone por cable y confía en el ordenador.
3. Abre Sideloadly, arrastra la IPA, mete tu Apple ID y pulsa *Start*.
4. En el iPhone: *Ajustes > General > VPN y gestión de dispositivos* > confía en tu
   perfil de desarrollador.

Con **AltStore/SideStore** (https://altstore.io) es igual, pero AltServer se queda
corriendo en el PC y **refresca la app solo por WiFi** mientras iPhone y PC estén en la
misma red. Recomendado si no quieres reinstalar a mano.

## 3. Límites del Apple ID gratuito

Esto es de Apple, no de la app:

- La app **caduca a los 7 días**. Hay que volver a firmarla (AltStore lo automatiza).
- Máximo **3 apps** firmadas con Apple ID gratuito a la vez.
- **10 identificadores de app** cada 7 días: no reinstales en bucle sin motivo.

Con la cuenta de desarrollador de pago (99 $/año) las builds duran 1 año y se puede
firmar en el propio CI.

## 4. La primera vez que la abras

iOS pide permiso de **red local** al buscar la TV. Si lo deniegas, la lista sale vacía
para siempre hasta que lo actives en *Ajustes > ChamoController > Red local*.

El emparejamiento requiere que la TV esté encendida y en la misma WiFi. Si no aparece
ninguna TV, usa *Añadir por IP* con la dirección que ves en los ajustes de red de la TV.

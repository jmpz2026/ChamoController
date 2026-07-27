# Reglas de R8 para ChamoController.
#
# Sin esto la compilacion de release compila pero revienta en tiempo de ejecucion:
# protobuf y BouncyCastle resuelven cosas por reflexion, que R8 no puede ver.

# --- protobuf-javalite ---
# GeneratedMessageLite construye y rellena los mensajes leyendo sus campos por
# reflexion a partir de la informacion generada. Si R8 los renombra o los borra,
# parsear o serializar falla, y aqui eso es todo el protocolo de la TV.
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
    <methods>;
}
-keep class com.chamo.controller.protocol.androidtv.proto.** { *; }
-dontwarn com.google.protobuf.**

# --- BouncyCastle ---
# El proveedor se instancia por nombre y los algoritmos se buscan por cadena de
# texto, asi que la ofuscacion rompe la generacion del certificado de cliente.
-keep class org.bouncycastle.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# --- Coroutines ---
-dontwarn kotlinx.coroutines.**

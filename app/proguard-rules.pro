# Ktor, OkHttp, Compose und kotlinx.serialization bringen eigene Regeln mit.
# Ktor-Logging zeigt auf SLF4J, das auf Android fehlt und nicht gebraucht wird.
-dontwarn org.slf4j.**
# Lesbare Zeilennummern in Absturzberichten der Play Console (mapping.txt steckt im AAB).
-keepattributes SourceFile,LineNumberTable

# Release build shrinking (R8). Most libraries bring their own rules; these are the rest.

# Microsoft sign-in brings a crypto library with optional parts that aren't included and aren't used.
-dontwarn com.google.crypto.tink.subtle.**
-dontwarn org.bouncycastle.**

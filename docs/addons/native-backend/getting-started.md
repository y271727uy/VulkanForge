# Getting started

An addon discovers the contract through ExtensionContext:

    NativeBackendAccess access = context.nativeBackend();

Registration is descriptive and does not load a library. Initialization is
explicit:

    NativeBackendRegistration registration = access.register(backend);
    NativeBackendStatus status = access.initialize(backend.metadata().id());

The returned status is a snapshot. Check isUsable() before using any future
specialized service. Always close the registration during addon shutdown.

The public example under docs/addons/examples/NativeBackendAddon.java uses a
managed mock lifecycle and does not contain JNI, C++, native handles, or a
native library dependency.

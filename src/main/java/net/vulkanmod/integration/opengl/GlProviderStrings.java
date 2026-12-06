package net.vulkanmod.integration.opengl;

interface GlProviderStrings {
    GlProviderStrings EMPTY = new GlProviderStrings() {
        @Override
        public long getString(int name, GlProviderCallContext context) { return 0L; }

        @Override
        public long getStringi(int name, int index, GlProviderCallContext context) { return 0L; }
    };

    long getString(int name, GlProviderCallContext context);
    long getStringi(int name, int index, GlProviderCallContext context);
}

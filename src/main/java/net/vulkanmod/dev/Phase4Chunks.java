package net.vulkanmod.dev;

import java.util.*;

/** Separate worker profile. Nanosecond scopes perturb tiny vertex operations; never enabled in headlines. */
public final class Phase4Chunks {
    public static final boolean ENABLED = PerformanceProbe.ENABLED && Boolean.getBoolean("vulkanmod.performance.chunkDetail");
    public enum Scope { MATERIAL, BLOCK_ATTRIBUTES, MID_UV_AND_PACK, TANGENT, NORMAL, VERTEX, MID_BLOCK, GROWTH }
    public static final class Row {
        public String scene, populationDigest; public int blockCount; private transient byte[] population = new byte[16384]; public int x,y,z; public boolean shader;
        public long elapsedNs, outputBytes, outputCapacity, growths, movedGrowths, retainedBytesAtGrowth;
        public long[] exclusiveNs=new long[Scope.values().length], calls=new long[Scope.values().length];
        private long started;
        private long[] children=new long[16]; private int depth;
        private Row previous;
    }
    private static final ThreadLocal<Row> current=new ThreadLocal<>();
    private static final List<Row> rows=new ArrayList<>();
    public static void begin(int x,int y,int z,boolean shader) {
        if(!ENABLED)return;
        Row r=new Row();r.previous=current.get();r.scene=PerformanceChunks.scene;r.x=x;r.y=y;r.z=z;r.shader=shader;r.started=System.nanoTime();current.set(r);
    }
    public static void end() {
        if(!ENABLED)return;
        Row r=current.get();if(r==null)return;r.elapsedNs=System.nanoTime()-r.started;
        try { r.populationDigest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(r.population)); }
        catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
        r.population=null; synchronized(rows){rows.add(r);}current.set(r.previous);r.previous=null;
    }
    public static void blockState(int state) { if(!ENABLED)return; Row r=current.get();if(r==null)return;int i=r.blockCount++*4; for(int j=0;j<4;j++)r.population[i+j]=(byte)(state >>> (j*8)); }
    public static Object snapshot(){synchronized(rows){return new ArrayList<>(rows);}}
    public static long start(Scope scope){if(!ENABLED)return 0;Row r=current.get();if(r==null)return 0;r.children[r.depth++]=0;return System.nanoTime();}
    public static void stop(Scope scope,long start){if(start==0)return;Row r=current.get();long elapsed=System.nanoTime()-start;int depth=--r.depth;r.exclusiveNs[scope.ordinal()]+=elapsed-r.children[depth];r.calls[scope.ordinal()]++;if(depth>0)r.children[depth-1]+=elapsed;}
    public static void growth(long oldAddress,long newAddress,int retained){if(!ENABLED)return;Row r=current.get();if(r!=null){r.growths++;r.retainedBytesAtGrowth+=retained;if(oldAddress!=newAddress)r.movedGrowths++;}}
    public static void output(int bytes,int capacity){if(!ENABLED)return;Row r=current.get();if(r!=null){r.outputBytes+=bytes;r.outputCapacity+=capacity;}}
}

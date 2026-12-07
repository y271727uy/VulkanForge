package com.mojang.blaze3d.vertex;
/** Only builder lifecycle and vertex presence, never GUI ownership logic. */
public final class BufferBuilder {
    private boolean building; private int vertices;
    public void begin(){if(building)throw new IllegalStateException("already building"); building=true;vertices=0;}
    public void vertex(){if(!building)throw new IllegalStateException("not building");vertices++;}
    public boolean building(){return building;}
    public boolean isCurrentBatchEmpty(){return vertices==0;}
    public void end(){if(!building)throw new IllegalStateException("not building");building=false;vertices=0;}
    public void discard(){building=false;vertices=0;}
}

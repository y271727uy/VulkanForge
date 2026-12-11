package net.vulkanmod.integration.opengl.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

/** Actual optimized SPIR-V fragment Output reflection; no source-text activity guesses. */
public final class GlFragmentOutputReflection {
    private GlFragmentOutputReflection() { }
    public record Output(int location,int index,int numericType,int components,int count,boolean array) {
        public String type(){return components==1?(numericType==0?"float":numericType==1?"int":"uint"):
                (numericType==0?"vec":numericType==1?"ivec":"uvec")+components;}
    }
    /** Map key of an output: its location, offset by the dual-source index (index 0 keys are plain locations). */
    public static int key(int location,int index){return location|(index<<16);}
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException("fragment SPIR-V: "+reason);}
    /** Active outputs keyed by {@link #key}. */
    public static Map<Integer,Output> reflect(byte[] bytes) {
        if(bytes==null||bytes.length<20||bytes.length%4!=0)throw invalid("truncated header");
        var words=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        if(words.get(0)!=0x07230203)throw invalid("bad magic");
        Map<Integer,int[]> types=new HashMap<>();
        Map<Integer,Integer> pointers=new HashMap<>(),locations=new HashMap<>(),indices=new HashMap<>(),constants=new HashMap<>();
        Set<Integer> builtins=new HashSet<>();
        var variables=new ArrayList<int[]>();
        Map<Integer,List<Integer>> aliases=new HashMap<>();
        List<Integer> writes=new ArrayList<>();
        for(int i=5;i<words.limit();) {
            int header=words.get(i),size=header>>>16,op=header&65535;
            if(size==0||size>words.limit()-i)throw invalid("malformed instruction");
            switch(op) {
                case 21 -> {if(size!=4)throw invalid("OpTypeInt");types.put(words.get(i+1),new int[]{op,words.get(i+2),words.get(i+3)});}
                case 22 -> {if(size!=3)throw invalid("OpTypeFloat");types.put(words.get(i+1),new int[]{op,words.get(i+2)});}
                case 23,28 -> {if(size!=4)throw invalid("vector/array type");types.put(words.get(i+1),new int[]{op,words.get(i+2),words.get(i+3)});}
                case 32 -> {if(size!=4)throw invalid("OpTypePointer");pointers.put(words.get(i+1),words.get(i+3));}
                case 43 -> {if(size==4)constants.put(words.get(i+2),words.get(i+3));}
                case 59 -> {if(size<4)throw invalid("OpVariable");if(words.get(i+3)==3)variables.add(new int[]{words.get(i+1),words.get(i+2)});}
                case 62,63 -> {if(size<3)throw invalid("store/copy memory");writes.add(words.get(i+1));}
                case 65,66,67 -> {if(size<4)throw invalid("access chain");aliases.put(words.get(i+2),List.of(words.get(i+3)));}
                case 83 -> {if(size!=4)throw invalid("copy object");aliases.put(words.get(i+2),List.of(words.get(i+3)));}
                case 169 -> {if(size!=6)throw invalid("select");aliases.put(words.get(i+2),List.of(words.get(i+4),words.get(i+5)));}
                case 245 -> {if(size<5||(size-3)%2!=0)throw invalid("phi");var sources=new ArrayList<Integer>();
                    for(int n=3;n<size;n+=2)sources.add(words.get(i+n));aliases.put(words.get(i+2),sources);}
                case 71 -> {if(size>=4) {int id=words.get(i+1),kind=words.get(i+2);
                    if(kind==30)locations.put(id,words.get(i+3));else if(kind==32)indices.put(id,words.get(i+3));else if(kind==11)builtins.add(id);}}
                default -> { }
            }
            i+=size;
        }
        // Optimizers retain some declared interface variables even when never
        // written. Activity requires a native write to that Output variable or
        // a pointer derived from it; source declarations alone prove nothing.
        Map<Integer,Set<Integer>> roots=new HashMap<>();
        for(int[] variable:variables)roots.put(variable[1],new HashSet<>(Set.of(variable[1])));
        boolean changed;
        do {
            changed=false;
            for(var alias:aliases.entrySet())for(int source:alias.getValue()) {
                var sourceRoots=roots.get(source);
                if(sourceRoots!=null)changed|=roots.computeIfAbsent(alias.getKey(),ignored->new HashSet<>()).addAll(sourceRoots);
            }
        } while(changed);
        Set<Integer> active=new HashSet<>();
        for(int write:writes)active.addAll(roots.getOrDefault(write,Set.of()));
        Map<Integer,Output> result=new LinkedHashMap<>();
        for(int[] variable:variables) {
            int id=variable[1];if(builtins.contains(id)||!active.contains(id))continue;
            Integer location=locations.get(id),pointee=pointers.get(variable[0]);
            if(location==null)continue; // Built-in interface blocks have no user Location.
            if(location<0||pointee==null)throw invalid("output location/pointer");
            int[] type=types.get(pointee);if(type==null)throw invalid("unsupported output type");
            int count=1;boolean array=type[0]==28;
            if(array) {
                Integer n=constants.get(type[2]);if(n==null||n<1)throw invalid("array length");count=n;
                type=types.get(type[1]);if(type==null||type[0]==28)throw invalid("nested output array unsupported");
            }
            int components=1;
            if(type[0]==23){components=type[2];type=types.get(type[1]);}
            if(type==null||(type[0]!=21&&type[0]!=22)||type[1]!=32||components<1||components>4)
                throw invalid("only 32-bit float/int/uint scalar/vector outputs supported");
            int numeric=type[0]==22?0:type[2]==0?2:1;
            var output=new Output(location,indices.getOrDefault(id,0),numeric,components,count,array);
            if(output.index()<0||output.index()>1)throw invalid("output index");
            if(result.putIfAbsent(key(location,output.index()),output)!=null)throw invalid("overlapping output base locations");
        }
        return Collections.unmodifiableMap(result);
    }
}

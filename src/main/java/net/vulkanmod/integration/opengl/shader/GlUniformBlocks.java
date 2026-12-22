package net.vulkanmod.integration.opengl.shader;

import java.util.*;
import java.util.regex.*;

/** Audited top-level declaration scanner and std140 layout. Input has been preprocessed by shaderc. */
final class GlUniformBlocks {
    static class Failure extends RuntimeException { Failure(String message) { super(message); } }
    record Segment(String text,int start,int end) { }
    record Member(String type,String name,int count,boolean array,int offset,int stride,boolean rowMajor) { }
    /** A global {@code struct Name { ... };} definition; the body is laid out only if a uniform block uses it. */
    record StructType(String name,String body,int start,int end) {
        String text(){return "struct "+name+"{"+body+"};\n";}
        boolean sameAs(StructType other){return body.replaceAll("\\s+","").equals(other.body.replaceAll("\\s+",""));}
    }
    /**
     * {@code members} are the GL-visible leaves (struct members flattened to {@code member.field} names with
     * absolute std140 offsets); {@code declared} are the block's own top-level members, re-emitted for Vulkan.
     */
    record Block(String name,String instance,Integer initialBinding,List<Member> members,int size,int start,int end,List<Member> declared) {
        Block(String name,String instance,Integer initialBinding,List<Member> members,int size,int start,int end) {
            this(name,instance,initialBinding,members,size,start,end,members);
        }
        String vulkan(int binding) {
            StringBuilder result=new StringBuilder("layout(std140,set=0,binding="+binding+") uniform "+name+" {\n");
            for(var member:declared) {
                result.append(member.rowMajor?"layout(row_major,offset=":"layout(offset=").append(member.offset).append(") ").append(member.type).append(' ').append(member.name);
                if(member.array)result.append('[').append(member.count).append(']');
                result.append(";\n");
            }
            result.append('}');if(instance!=null)result.append(' ').append(instance);
            return result.append(";\n").toString();
        }
        boolean sameLayout(Block other) { return members.equals(other.members)&&size==other.size; }
    }
    private static final Pattern BLOCK=Pattern.compile("layout\\s*\\(([^()]*)\\)\\s*uniform\\s+(\\w+)\\s*\\{(.*)}\\s*(\\w+)?\\s*;",Pattern.DOTALL);
    private static final Pattern STRUCT=Pattern.compile("struct\\s+([A-Za-z_]\\w*)\\s*\\{(.*)}\\s*;",Pattern.DOTALL);
    /** {@code type name}, {@code type name[N]} or the equivalent GLSL form {@code type[N] name} (bound in group 3 or 5), row-major or not. */
    private static final Pattern MEMBER=Pattern.compile("(layout\\s*\\(\\s*row_major\\s*\\)\\s*)?(\\w+)(?:\\s*\\[\\s*(\\d+)\\s*]\\s*|\\s+)([A-Za-z_]\\w*)\\s*(?:\\[\\s*(\\d+)\\s*])?\\s*",Pattern.DOTALL);
    /** What precedes the brace of an in/out interface block; a function's parameter list never matches. */
    private static final Pattern INTERFACE_HEAD=Pattern.compile("(?:layout\\s*\\([^()]*\\)\\s*)?(?:(?:flat|smooth|noperspective|centroid)\\s+)*(?:in|out)\\s+\\w+");
    private GlUniformBlocks() { }
    static List<Segment> segments(String source) {
        // Mask preprocessor lines but retain all positions for subsequent source replacement.
        // Use the original length: directives can appear between declarations, so deleting them is not sufficient.
        StringBuilder masked=new StringBuilder(source);Matcher directives=Pattern.compile("(?m)^[ \\t]*#[^\\n]*").matcher(source);
        while(directives.find())for(int i=directives.start();i<directives.end();i++)masked.setCharAt(i,' ');
        String text=masked.toString();List<Segment> result=new ArrayList<>();int start=0,parens=0;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if(c=='(')parens++;else if(c==')')parens--;
            if(c=='{'&&parens==0) {
                String head=text.substring(start,i).trim();boolean declaration=word(head,"uniform")||word(head,"buffer")||word(head,"struct")||INTERFACE_HEAD.matcher(head).matches();
                int depth=1,j=i+1;for(;j<text.length()&&depth>0;j++){char next=text.charAt(j);if(next=='{')depth++;else if(next=='}')depth--;}
                if(depth!=0)throw failure("unclosed global block");
                if(!declaration) {i=j-1;start=j;continue;} // Function body; local declarations are not global interfaces.
                i=j-1;
            }
            if(c==';'&&parens==0) {
                int first=start;while(first<=i&&Character.isWhitespace(text.charAt(first)))first++;
                if(first<=i)result.add(new Segment(text.substring(first,i+1),first,i+1));start=i+1;
            }
        }
        return result;
    }
    static boolean word(String text,String word) {return Pattern.compile("\\b"+word+"\\b").matcher(text).find();}
    /** Struct definitions with a declarator ({@code struct S {...} s;}) are not accepted as global interfaces. */
    static StructType parseStruct(Segment segment) {
        Matcher matcher=STRUCT.matcher(segment.text);
        if(!matcher.matches())throw failure("struct definitions with declarators are unsupported: "+segment.text);
        return new StructType(matcher.group(1),matcher.group(2),segment.start,segment.end);
    }
    static Block parse(Segment segment) { return parse(segment,Map.of()); }
    static Block parse(Segment segment,Map<String,StructType> structs) {
        String text=segment.text;
        if(word(text,"buffer"))throw failure("SSBO buffer blocks are unsupported");
        Matcher matcher=BLOCK.matcher(text);
        if(!matcher.matches())throw failure("uniform block requires explicit layout(std140); unsupported block shape/layout (shared, packed, row_major, struct or block arrays)");
        boolean std140=false;Integer binding=null;
        for(String item:matcher.group(1).split(",",-1)) {
            String qualifier=item.trim();
            if(qualifier.equals("std140")&&!std140)std140=true;
            else if(qualifier.matches("binding\\s*=\\s*\\d+")&&binding==null) {
                try {binding=Integer.parseInt(qualifier.substring(qualifier.indexOf('=')+1).trim());}
                catch(NumberFormatException e){throw failure("uniform block binding out of range");}
                if(binding>=net.vulkanmod.gl.GlBufferLimits.UNIFORM_BUFFER_BINDINGS)throw failure("uniform block binding exceeds "+net.vulkanmod.gl.GlBufferLimits.UNIFORM_BUFFER_BINDINGS+" binding points");
            } else throw failure("unsupported uniform block layout qualifier: "+qualifier+" (only std140 and binding are supported)");
        }
        if(!std140)throw failure("uniform block requires explicit std140 layout");
        List<Member> members=new ArrayList<>(),declared=new ArrayList<>();
        int size=layout(matcher.group(3),0,"",false,structs,new HashSet<>(),members,declared,"uniform block");
        if(members.isEmpty())throw failure("empty uniform block unsupported");
        return new Block(matcher.group(2),matcher.group(4),binding,List.copyOf(members),align(size,16),segment.start,segment.end,List.copyOf(declared));
    }
    /**
     * Places a struct-typed uniform (array) in a std140 block after {@code base}: its leaves go to {@code leaves}, the
     * variable itself to {@code declared}. Returns the end offset.
     */
    static int place(String type,String name,int count,boolean array,int base,Map<String,StructType> structs,List<Member> leaves,List<Member> declared) {
        return layout(type+" "+name+(array?"["+count+"]":"")+";",base,"",false,structs,new HashSet<>(),leaves,declared,"uniform");
    }
    /**
     * std140 layout of a member list starting at {@code base}: leaves go to {@code leaves} with absolute offsets,
     * top-level members to {@code declared} (null inside structs). Structs align to 16 and round their size to 16.
     * Returns the end offset of the last member.
     */
    private static int layout(String body,int base,String prefix,boolean rowMajor,Map<String,StructType> structs,Set<String> nesting,
                              List<Member> leaves,List<Member> declared,String owner) {
        Set<String> names=new HashSet<>();int size=base;
        String[] fields=body.split(";",-1);
        if(!fields[fields.length-1].isBlank())throw failure(owner+" member must end with semicolon");
        for(int i=0;i<fields.length-1;i++) {
            Matcher member=MEMBER.matcher(fields[i].trim());
            if(!member.matches())throw failure("unsupported std140 member shape/layout: "+fields[i].trim());
            if(member.group(3)!=null&&member.group(5)!=null)throw failure("arrays of arrays in uniform blocks are unsupported: "+fields[i].trim());
            String bound=member.group(3)!=null?member.group(3):member.group(5);
            String type=member.group(2),name=member.group(4);boolean array=bound!=null,rows140=rowMajor||member.group(1)!=null;
            if(type.matches("mat([234])x\\1"))type=type.substring(0,4); // GLSL square-matrix aliases have identical types.
            if(!names.add(name))throw failure("duplicate "+owner+" member: "+name);
            StructType struct=structs.get(type);
            if(struct!=null) {
                if(!nesting.add(type))throw failure("recursive struct in uniform block: "+type);
                int offset=align(size,16),elements=array?bound(bound):1,structSize=0;
                for(int element=0;element<elements;element++) {
                    int start=offset+element*structSize;
                    int end=layout(struct.body(),start,prefix+name+(array?"["+element+"].":"."),rows140,structs,nesting,leaves,null,"struct "+type);
                    structSize=align(end-start,16);
                    if(offset+(long)structSize*elements>net.vulkanmod.gl.GlBufferLimits.MAX_UNIFORM_BLOCK_SIZE)throw failure("uniform block exceeds audited 64KiB bound");
                }
                nesting.remove(type);
                if(declared!=null)declared.add(new Member(type,name,elements,array,offset,structSize,rows140));
                structSize*=elements;
                size=offset+structSize;continue;
            }
            int columns=type.matches("mat[234](?:x[234])?")?type.charAt(3)-'0':0;
            int rows=columns>0?(type.length()>4?type.charAt(5)-'0':columns):0;
            int components=columns>0?columns*rows:type.matches("[biu]?vec[234]")?type.charAt(type.length()-1)-'0':Set.of("float","int","uint","bool").contains(type)?1:0;
            if(components==0)throw failure("unsupported std140 member type (no struct/opaque/double types): "+type);
            int alignment=columns>0||components>=3?16:components==2?8:4;
            rows140&=columns>0;
            int stride=columns>0?(rows140?rows:columns)*16:components*4;
            int count=1;
            if(array) {
                count=bound(bound);
                alignment=Math.max(alignment,16);stride=align(stride,16);
            }
            int offset=align(size,alignment);long end=offset+(long)stride*count;
            if(end>net.vulkanmod.gl.GlBufferLimits.MAX_UNIFORM_BLOCK_SIZE)throw failure("uniform block exceeds audited 64KiB bound");
            Member leaf=new Member(type,prefix+name,count,array,offset,stride,rows140);leaves.add(leaf);
            if(declared!=null)declared.add(leaf);
            size=(int)end;
        }
        if(names.isEmpty())throw failure("empty "+owner+" unsupported");
        return size;
    }
    private static int bound(String text) {
        int count;
        try {count=Integer.parseInt(text);}catch(NumberFormatException e){throw failure("std140 member array bound too large");}
        if(count<1)throw failure("std140 member array must have a positive fixed bound");
        return count;
    }
    private static int align(int value,int alignment){return (value+alignment-1)/alignment*alignment;}
    private static Failure failure(String message){return new Failure(message);}
}

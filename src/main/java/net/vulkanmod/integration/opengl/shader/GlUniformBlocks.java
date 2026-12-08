package net.vulkanmod.integration.opengl.shader;

import java.util.*;
import java.util.regex.*;

/** Audited top-level declaration scanner and std140 layout. Input has been preprocessed by shaderc. */
final class GlUniformBlocks {
    static class Failure extends RuntimeException { Failure(String message) { super(message); } }
    record Segment(String text,int start,int end) { }
    record Member(String type,String name,int count,boolean array,int offset,int stride) { }
    record Block(String name,String instance,Integer initialBinding,List<Member> members,int size,int start,int end) {
        String vulkan(int binding) {
            StringBuilder result=new StringBuilder("layout(std140,set=0,binding="+binding+") uniform "+name+" {\n");
            for(var member:members) {
                result.append("layout(offset=").append(member.offset).append(") ").append(member.type).append(' ').append(member.name);
                if(member.array)result.append('[').append(member.count).append(']');
                result.append(";\n");
            }
            result.append('}');if(instance!=null)result.append(' ').append(instance);
            return result.append(";\n").toString();
        }
        boolean sameLayout(Block other) { return members.equals(other.members)&&size==other.size; }
    }
    private static final Pattern BLOCK=Pattern.compile("layout\\s*\\(([^()]*)\\)\\s*uniform\\s+(\\w+)\\s*\\{(.*)}\\s*(\\w+)?\\s*;",Pattern.DOTALL);
    private static final Pattern MEMBER=Pattern.compile("(\\w+)\\s+([A-Za-z_]\\w*)\\s*(?:\\[\\s*(\\d+)\\s*])?\\s*",Pattern.DOTALL);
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
                String head=text.substring(start,i).trim();boolean declaration=word(head,"uniform")||word(head,"buffer")||word(head,"struct");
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
    static Block parse(Segment segment) {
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
        List<Member> members=new ArrayList<>();Set<String> names=new HashSet<>();int size=0;
        String body=matcher.group(3);String[] fields=body.split(";",-1);
        if(!fields[fields.length-1].isBlank())throw failure("uniform block member must end with semicolon");
        for(int i=0;i<fields.length-1;i++) {
            Matcher member=MEMBER.matcher(fields[i].trim());
            if(!member.matches())throw failure("unsupported std140 member shape/layout: "+fields[i].trim());
            String type=member.group(1),name=member.group(2);boolean array=member.group(3)!=null;
            if(type.matches("mat([234])x\\1"))type=type.substring(0,4); // GLSL square-matrix aliases have identical types.
            if(!names.add(name))throw failure("duplicate uniform block member: "+name);
            int columns=type.matches("mat[234](?:x[234])?")?type.charAt(3)-'0':0;
            int rows=columns>0?(type.length()>4?type.charAt(5)-'0':columns):0;
            int components=columns>0?columns*rows:type.matches("[biu]?vec[234]")?type.charAt(type.length()-1)-'0':Set.of("float","int","uint","bool").contains(type)?1:0;
            if(components==0)throw failure("unsupported std140 member type (no struct/opaque/double types): "+type);
            int alignment=columns>0||components>=3?16:components==2?8:4;
            int stride=columns>0?columns*16:components*4;
            int count=1;
            if(array) {
                try {count=Integer.parseInt(member.group(3));}catch(NumberFormatException e){throw failure("std140 member array bound too large");}
                if(count<1)throw failure("std140 member array must have a positive fixed bound");
                alignment=Math.max(alignment,16);stride=align(stride,16);
            }
            int offset=align(size,alignment);long end=offset+(long)stride*count;
            if(end>net.vulkanmod.gl.GlBufferLimits.MAX_UNIFORM_BLOCK_SIZE)throw failure("uniform block exceeds audited 64KiB bound");
            members.add(new Member(type,name,count,array,offset,stride));size=(int)end;
        }
        if(members.isEmpty())throw failure("empty uniform block unsupported");
        return new Block(matcher.group(2),matcher.group(4),binding,List.copyOf(members),align(size,16),segment.start,segment.end);
    }
    private static int align(int value,int alignment){return (value+alignment-1)/alignment*alignment;}
    private static Failure failure(String message){return new Failure(message);}
}

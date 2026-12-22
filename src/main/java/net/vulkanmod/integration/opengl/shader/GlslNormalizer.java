package net.vulkanmod.integration.opengl.shader;

import java.util.*;
import java.util.regex.*;

/**
 * Rewrites the many legal spellings of desktop GLSL into the few the linker audits: one declarator per declaration,
 * literal array sizes, std140 uniform blocks, and no opaque types inside arrays or structs. Input is preprocessed.
 * <p>
 * Things that change their identifier on the way (an element of a sampler array, a word that became a keyword) get a
 * name from {@link #encode}; {@link #glName} recovers what the GL API calls them.
 */
final class GlslNormalizer {
    /** Hidden uniform: target height, 1 if rows are stored in GL order else -1, depth range near and far. */
    static final String FRAME="vulkanmod_Frame";
    private static final String MARK="vulkanmod_gl_";
    private static final Pattern ENCODED=Pattern.compile(MARK+"(\\w+)");
    private static final Pattern VERSION=Pattern.compile("(?m)^\\s*#\\s*version\\s+(\\d+)[^\\n]*");
    private static final Pattern FIRST_CODE=Pattern.compile("(?m)^\\h*(?![#\\s])(?=\\S)");
    private static final Pattern PRECISION=Pattern.compile("\\bprecision\\s+(?:highp|mediump|lowp)\\s+\\w+\\s*;|\\b(?:highp|mediump|lowp)\\b\\s*");
    /** Names GLSL 3.30 leaves to the author but Vulkan GLSL 4.50 reserves. */
    private static final Pattern RESERVED_LATER=Pattern.compile("layout\\s*\\([^()]*\\)|(?m:^\\s*#[^\\n]*)|\\b(sampler|samplerShadow|subpassInput(?:MS)?"
            +"|[iu]?texture(?:1D|2D|3D|Cube|2DRect|1DArray|2DArray|CubeArray|2DMS|2DMSArray|Buffer)"
            +"|sample|patch|precise|subroutine|buffer|shared|coherent|readonly|writeonly|restrict|atomic_uint)\\b");
    private static final String QUALIFIERS="(?:(?:flat|smooth|noperspective|centroid|invariant)\\s+)*";
    private static final Pattern DEFAULT_LAYOUT=Pattern.compile("layout\\s*\\(([^()]*)\\)\\s*uniform\\s*;");
    private static final Pattern STRUCT=Pattern.compile("([^{]*?)\\bstruct\\b\\s*(\\w+)?\\s*\\{(.*)}\\s*([^{}]*|[^{}]*=.*);",Pattern.DOTALL);
    private static final Pattern UNIFORM_BLOCK=Pattern.compile("(?:layout\\s*\\(([^()]*)\\)\\s*)?uniform\\s+(\\w+)\\s*\\{(.*)}\\s*(?:(\\w+)\\s*(?:\\[([^\\[\\]]*)])?)?\\s*;",Pattern.DOTALL);
    private static final Pattern FIELD=Pattern.compile("(?:layout\\s*\\(([^()]*)\\)\\s*)?(\\w+)\\s*(?:\\[([^\\[\\]]*)])?(.*)",Pattern.DOTALL);
    private static final Pattern CONSTANT=Pattern.compile("const\\s+u?int\\s+(.*);",Pattern.DOTALL);
    private static final Pattern VARIABLE=Pattern.compile("(layout\\s*\\([^()]*\\)\\s*)?("+QUALIFIERS+")(uniform|in|out)\\s+("+QUALIFIERS+")(\\w+)\\s*(?:\\[([^\\[\\]]*)])?\\s*([A-Za-z_].*);",Pattern.DOTALL);
    private static final Pattern DECLARATOR=Pattern.compile("\\s*([A-Za-z_]\\w*)\\s*(?:\\[([^\\[\\]]*)]\\s*)?(=.*)?",Pattern.DOTALL);
    private static final Pattern BOUND=Pattern.compile("\\[([^\\[\\]]*)]");

    /** {@code bound}: array size, or null for a plain field. */
    private record Field(boolean rowMajor,boolean columnMajor,String type,String name,Integer bound) {
        String text(){return type+" "+name+(bound==null?"":"["+bound+"]")+";";}
    }
    private final int type;
    private final String source;
    private final Map<String,Integer> constants=new HashMap<>();
    private final Map<String,List<Field>> structs=new HashMap<>();
    /** Expressions such as {@code t[2]} or {@code light.map} and the global that replaces them. */
    private final Map<String,String> replaced=new HashMap<>();
    private final Map<String,Integer> lengths=new HashMap<>();
    private final Set<String> roots=new LinkedHashSet<>();
    private boolean rowMajor;
    private int unnamed;

    private GlslNormalizer(String source,int type){this.source=source;this.type=type;}

    static String encode(String path) {
        return MARK+path.replaceAll("\\[(\\d+)]","_vma$1_").replace(".","_vmd_");
    }
    static String glName(String name) {
        while(name.contains(MARK))
            name=ENCODED.matcher(name).replaceAll(m->Matcher.quoteReplacement(m.group(1).replaceAll("_vma(\\d+)_","[$1]").replace("_vmd_",".")));
        return name;
    }
    private static GlProgramCompiler.Failure failure(String message){return new GlProgramCompiler.Failure(message);}

    // --- built-ins that do not exist, or mean something else, in Vulkan GLSL ------------------------------------------

    private static final Pattern FRAG_COORD=Pattern.compile("(?:layout\\s*\\(([^()]*)\\)\\s*)?in\\s+vec4\\s+gl_FragCoord\\s*;");
    private static final Pattern SHADOW=Pattern.compile("\\bshadow([12])D(Proj)?(Lod)?(?=\\s*\\()");
    private static final Pattern FRAG_DATA=Pattern.compile("\\bgl_FragData\\b\\s*(?:\\[\\s*(\\d+)\\s*])?");

    /** Before the author's shader is validated, as the validator does not know these either. */
    static String prepare(String source,int type) { return builtins(words(source),type); }
    private static final Pattern BLOCK_LAYOUT=Pattern.compile("\\blayout\\s*\\([^()]*\\)(?=\\s*uniform\\b)");
    private static String words(String source) {
        // The offsets of shared and packed blocks are the implementation's choice, and std140 is the one made here.
        source=BLOCK_LAYOUT.matcher(source).replaceAll(m->Matcher.quoteReplacement(m.group().replaceAll("\\b(?:shared|packed)\\b","std140")));
        source=PRECISION.matcher(source).replaceAll("");
        Matcher version=VERSION.matcher(source);
        int number=version.find()?Integer.parseInt(version.group(1)):110;
        String text=source;
        source=RESERVED_LATER.matcher(source).replaceAll(m->{
            String word=m.group(1);boolean rename=word!=null;
            if(rename)rename=switch(word) {
                case "sample","patch","precise","subroutine"->number<400&&!text.contains("GL_ARB_gpu_shader5")&&!text.contains("GL_ARB_sample_shading");
                case "coherent","readonly","writeonly","restrict","atomic_uint"->number<420&&!text.contains("GL_ARB_shader_image_load_store");
                case "buffer","shared"->number<430&&!text.contains("GL_ARB_shader_storage_buffer_object");
                default->true;
            };
            return Matcher.quoteReplacement(rename?MARK+word:m.group());
        });
        return source;
    }
    private static String builtins(String source,int type) {
        StringBuilder helpers=new StringBuilder();boolean frame=false;
        if(GlUniformBlocks.word(source,"gl_DepthRange")) {
            frame=true;source=source.replaceAll("\\bgl_DepthRange\\b","vulkanmod_depthRange()");
            helpers.append("struct vulkanmod_DepthRange{float near;float far;float diff;};vulkanmod_DepthRange vulkanmod_depthRange(){return vulkanmod_DepthRange(")
                    .append(FRAME).append(".z,").append(FRAME).append(".w,").append(FRAME).append(".w-").append(FRAME).append(".z);}");
        }
        if(type==GlProgramCompiler.FRAGMENT) {
            boolean upper=false,integer=false;
            Matcher coordinate=FRAG_COORD.matcher(source);
            while(coordinate.find())if(coordinate.group(1)!=null) {
                upper|=coordinate.group(1).contains("origin_upper_left");integer|=coordinate.group(1).contains("pixel_center_integer");
            }
            source=coordinate.replaceAll("");
            // Window space starts at the bottom in GL; Vulkan counts the target's rows as they are stored.
            if(GlUniformBlocks.word(source,"gl_FragCoord")) {
                frame=true;source=source.replaceAll("\\bgl_FragCoord\\b","vulkanmod_fragCoord()");
                String center=integer?"-0.5":"";
                helpers.append("vec4 vulkanmod_fragCoord(){return vec4(gl_FragCoord.x").append(center).append(",(").append(FRAME).append(upper?".y>0.0?":".y<0.0?")
                        .append(FRAME).append(".x-gl_FragCoord.y:gl_FragCoord.y)").append(center).append(",gl_FragCoord.zw);}");
            }
            if(GlUniformBlocks.word(source,"gl_PointCoord")) {
                frame=true;source=source.replaceAll("\\bgl_PointCoord\\b","vulkanmod_pointCoord()");
                helpers.append("vec2 vulkanmod_pointCoord(){return vec2(gl_PointCoord.x,").append(FRAME).append(".y<0.0?gl_PointCoord.y:1.0-gl_PointCoord.y);}");
            }
            if(GlUniformBlocks.word(source,"dFdy")) {
                frame=true;source=source.replaceAll("\\bdFdy\\b","vulkanmod_dFdy");
                for(String t:List.of("float","vec2","vec3","vec4"))
                    helpers.append(t).append(" vulkanmod_dFdy(").append(t).append(" v){return dFdy(v)*").append(FRAME).append(".y;}");
            }
            Matcher data=FRAG_DATA.matcher(source);int size=0;boolean dynamic=false;
            while(data.find()){if(data.group(1)==null)dynamic=true;else size=Math.max(size,Integer.parseInt(data.group(1))+1);}
            if(dynamic)size=GlShaderProgramStore.MAX_DRAW_BUFFERS;
            if(size>0) {
                source=source.replaceAll("\\bgl_FragData\\b","vulkanmod_FragData");
                helpers.append("out vec4 vulkanmod_FragData[").append(size).append("];");
            }
        }
        // GLSL 1.x shadow lookups return a vec4.
        Set<String> shadows=new LinkedHashSet<>();Matcher shadow=SHADOW.matcher(source);StringBuilder calls=new StringBuilder();
        while(shadow.find()) {
            String name=shadow.group();
            if(Pattern.compile("\\b\\w+\\s+"+name+"\\s*\\([^;{}]*\\)\\s*\\{").matcher(source).find())continue; // The author's own function.
            shadow.appendReplacement(calls,"vulkanmod_"+name);
            if(!shadows.add(name))continue;
            boolean projected=shadow.group(2)!=null,lod=shadow.group(3)!=null;
            String head="vec4 vulkanmod_"+name+"(sampler"+shadow.group(1)+"DShadow s,"+(projected?"vec4":"vec3")+" p",call="{return vec4(texture"+(projected?"Proj":"")+(lod?"Lod":"")+"(s,p";
            helpers.append(head).append(lod?",float l)":")").append(call).append(lod?",l));}":"));}");
            if(!lod&&type==GlProgramCompiler.FRAGMENT)helpers.append(head).append(",float b)").append(call).append(",b));}");
        }
        source=shadow.appendTail(calls).toString();
        if(helpers.length()==0)return source;
        if(frame)helpers.insert(0,"uniform vec4 "+FRAME+";");
        Matcher first=FIRST_CODE.matcher(source);
        return first.find()?source.substring(0,first.start())+helpers+"\n"+source.substring(first.start()):source;
    }

    // --- several shader objects of one stage --------------------------------------------------------------------------

    /** One source out of all shaders attached for a stage; declarations they share are kept once. */
    static String merge(List<String> sources) {
        if(sources.size()==1)return sources.get(0);
        int version=0;String versionLine="";Set<String> extensions=new LinkedHashSet<>(),seen=new HashSet<>();StringBuilder body=new StringBuilder();
        for(String source:sources) {
            Matcher line=VERSION.matcher(source);
            if(line.find()&&Integer.parseInt(line.group(1))>version){version=Integer.parseInt(line.group(1));versionLine=line.group().trim();}
            source=line.replaceAll("");
            Matcher extension=Pattern.compile("(?m)^\\s*#\\s*extension[^\\n]*").matcher(source);
            while(extension.find())extensions.add(extension.group().trim());
            source=extension.replaceAll("");
            int cursor=0;
            for(var segment:GlUniformBlocks.segments(source)) {
                if(seen.add(segment.text().replaceAll("\\s+","")))continue;
                body.append(source,cursor,segment.start());cursor=segment.end();
            }
            body.append(source,cursor,source.length()).append('\n');
        }
        return versionLine+"\n"+String.join("\n",extensions)+"\n"+body;
    }

    // --- declarations -------------------------------------------------------------------------------------------------

    static String normalize(String source,int type) {
        return new GlslNormalizer(source,type).run();
    }
    private String run() {
        StringBuilder result=new StringBuilder();int cursor=0;
        for(var segment:GlUniformBlocks.segments(source)) {
            String text=declaration(segment.text());
            if(text==null)continue;
            result.append(source,cursor,segment.start()).append(text);cursor=segment.end();
        }
        return expand(result.append(source,cursor,source.length()).toString());
    }
    /** Null when the declaration is to be left alone. */
    private String declaration(String text) {
        Matcher matcher=DEFAULT_LAYOUT.matcher(text);
        if(matcher.matches()) {
            for(String item:matcher.group(1).split(","))
                if(item.trim().equals("row_major"))rowMajor=true;else if(item.trim().equals("column_major"))rowMajor=false;
            return "";
        }
        if(GlUniformBlocks.word(text,"struct")&&(matcher=STRUCT.matcher(text)).matches()) {
            String name=matcher.group(2)==null?"vulkanmod_Struct"+unnamed++:matcher.group(2);
            var fields=fields(matcher.group(3),"struct "+name);structs.put(name,fields);
            StringBuilder body=new StringBuilder();
            for(var field:fields)if(!opaque(field.type))body.append(field.text());
            String definition=body.length()==0?"":"struct "+name+"{"+body+"};",variables=matcher.group(4).trim();
            if(variables.isEmpty())return definition;
            String variable=matcher.group(1)+" "+name+" "+variables+";";variable=variable.trim();
            String rewritten=declaration(variable);
            return definition+(rewritten==null?variable:rewritten);
        }
        matcher=UNIFORM_BLOCK.matcher(text);
        if(matcher.matches())return uniformBlock(matcher);
        if(text.contains("{")&&!text.contains("="))return BOUND.matcher(text).replaceAll(m->m.group(1).isBlank()?"[]":"["+size(m.group(1),text)+"]");
        matcher=CONSTANT.matcher(text);
        if(matcher.matches()) {
            for(String item:split(matcher.group(1))) {
                int equals=item.indexOf('=');Integer value=equals<0?null:evaluate(item.substring(equals+1));
                if(value!=null)constants.put(item.substring(0,equals).trim(),value);
            }
            return null;
        }
        matcher=VARIABLE.matcher(text);
        return matcher.matches()?variables(matcher,text):null;
    }
    private List<Field> fields(String body,String owner) {
        List<Field> result=new ArrayList<>();
        for(String item:body.split(";")) {
            if(item.isBlank())continue;
            Matcher field=FIELD.matcher(item.trim());
            if(!field.matches())throw failure("unsupported member in "+owner+": "+item.trim());
            String layout=field.group(1)==null?"":field.group(1);
            for(String declarator:split(field.group(4))) {
                Matcher variable=DECLARATOR.matcher(declarator);
                if(!variable.matches()||variable.group(3)!=null||field.group(3)!=null&&variable.group(2)!=null)
                    throw failure("unsupported member in "+owner+": "+item.trim());
                String bound=field.group(3)!=null?field.group(3):variable.group(2);
                result.add(new Field(GlUniformBlocks.word(layout,"row_major"),GlUniformBlocks.word(layout,"column_major"),
                        field.group(2),variable.group(1),bound==null?null:size(bound,item)));
            }
        }
        return result;
    }
    private String uniformBlock(Matcher block) {
        boolean rows=rowMajor;Integer binding=null;String name=block.group(2),instance=block.group(4);
        if(block.group(1)!=null)for(String item:block.group(1).split(",")) {
            String qualifier=item.trim();
            if(qualifier.equals("row_major"))rows=true;
            else if(qualifier.equals("column_major"))rows=false;
            else if(qualifier.startsWith("binding")&&qualifier.contains("=")) {
                binding=evaluate(qualifier.substring(qualifier.indexOf('=')+1));
                if(binding==null)throw failure("unsupported uniform block binding: "+qualifier);
            } else if(!qualifier.equals("std140"))throw failure("unsupported uniform block layout qualifier: "+qualifier);
        }
        StringBuilder body=new StringBuilder();
        for(var field:fields(block.group(3),"uniform block "+name)) {
            if((rows||field.rowMajor)&&!field.columnMajor&&(field.type.startsWith("mat")||structs.containsKey(field.type)))body.append("layout(row_major) ");
            body.append(field.text());
        }
        if(block.group(5)==null)return uniformBlock(binding,name,body,instance);
        int count=size(block.group(5),name);StringBuilder result=new StringBuilder();
        for(int i=0;i<count;i++) {
            String element=encode(instance+"["+i+"]");replaced.put(instance+"["+i+"]",element);
            result.append(uniformBlock(binding==null?null:Integer.valueOf(binding+i),encode(name+"["+i+"]"),body,element));
        }
        roots.add(instance);lengths.put(instance,count);
        return result.toString();
    }
    private static String uniformBlock(Integer binding,String name,CharSequence body,String instance) {
        return "layout(std140"+(binding==null?"":",binding="+binding)+") uniform "+name+" {"+body+"}"+(instance==null?"":" "+instance)+";";
    }
    private String variables(Matcher variable,String text) {
        String layout=variable.group(1)==null?"":variable.group(1).trim()+" ",storage=variable.group(3),dataType=variable.group(5);
        String qualifiers=variable.group(2)+variable.group(4),kept="";
        // Order matters only before GLSL 4.20; smooth is the default, and only outputs can be invariant.
        for(String qualifier:List.of("invariant","flat","noperspective","centroid"))
            if(GlUniformBlocks.word(qualifiers,qualifier)&&!(qualifier.equals("invariant")&&!storage.equals("out")))kept+=qualifier+" ";
        boolean uniform=storage.equals("uniform"),perVertex=type==GlProgramCompiler.GEOMETRY&&storage.equals("in");
        StringBuilder result=new StringBuilder();
        for(String item:split(variable.group(7))) {
            Matcher declarator=DECLARATOR.matcher(item);
            if(!declarator.matches()||variable.group(6)!=null&&declarator.group(2)!=null)throw failure("unsupported global declaration layout/shape: "+text);
            String name=declarator.group(1),bound=variable.group(6)!=null?variable.group(6):declarator.group(2);
            String initial=declarator.group(3)==null?"":declarator.group(3);
            if(name.startsWith("gl_"))return null;
            Integer count=null;
            if(bound!=null&&!(perVertex&&bound.isBlank()))count=bound.isBlank()?usedSize(name):Integer.valueOf(size(bound,text));
            if(uniform&&opaque(dataType)) {
                samplers(result,layout,dataType,name,count);
                if(!hollow(dataType))result.append("uniform ").append(dataType).append(' ').append(name).append(count==null?"":"["+count+"]").append(';');
                continue;
            }
            result.append(layout).append(kept).append(storage).append(' ').append(dataType).append(' ').append(name)
                    .append(count!=null?"["+count+"]":bound!=null?"[]":"").append(initial).append(';');
        }
        return result.toString();
    }
    /** GL sizes an array declared without a size by the largest constant index used on it. */
    private int usedSize(String name) {
        int size=0;Matcher use=Pattern.compile("\\b"+name+"\\s*\\[\\s*(\\d+)\\s*]").matcher(source);
        while(use.find())size=Math.max(size,Integer.parseInt(use.group(1))+1);
        return Math.max(1,size);
    }
    private static boolean sampler(String type){return GlSamplerType.fromGlsl(type)!=null||type.matches("[iu]?sampler\\w+");}
    /** A sampler, or a struct with one somewhere inside. */
    private boolean opaque(String type) {
        return sampler(type)||structs.containsKey(type)&&structs.get(type).stream().anyMatch(field->opaque(field.type));
    }
    /** Nothing is left of the type once its samplers are taken out. */
    private boolean hollow(String type) {
        return sampler(type)||structs.containsKey(type)&&structs.get(type).stream().allMatch(field->hollow(field.type));
    }
    /** Declares every sampler below {@code path} as a uniform of its own. */
    private void samplers(StringBuilder out,String layout,String type,String path,Integer count) {
        if(!opaque(type))return;
        if(count!=null) {
            lengths.put(path,count);roots.add(path.replaceAll("[\\[.].*",""));
            for(int i=0;i<count;i++)samplers(out,layout,type,path+"["+i+"]",null);
            return;
        }
        if(sampler(type)) {
            boolean plain=path.matches("\\w+");String name=plain?path:encode(path);
            if(!plain){replaced.put(path,name);roots.add(path.replaceAll("[\\[.].*",""));}
            out.append(plain?layout:elementLayout(layout,path)).append("uniform ").append(type).append(' ').append(name).append(';');
        } else for(var field:structs.get(type))samplers(out,layout,field.type,path+"."+field.name,field.bound);
    }

    private static final Pattern LOCATION=Pattern.compile("\\blocation\\s*=\\s*(\\d+)");
    /** Consecutive elements of an array have consecutive locations. */
    private static String elementLayout(String layout,String path) {
        Matcher location=LOCATION.matcher(layout);if(!location.find())return layout;
        Matcher element=Pattern.compile("\\w+\\[(\\d+)]").matcher(path);
        if(!element.matches())throw failure("explicit location of a struct with samplers is unsupported: "+path);
        return location.replaceFirst("location="+(Integer.parseInt(location.group(1))+Integer.parseInt(element.group(1))));
    }

    // --- expressions --------------------------------------------------------------------------------------------------

    /** Replaces every use of a split-up object. GLSL 3.30 only allows constant indices on these. */
    private String expand(String text) {
        if(replaced.isEmpty())return text;
        Matcher root=Pattern.compile("\\b(?:"+String.join("|",roots)+")\\b").matcher(text);
        StringBuilder result=new StringBuilder();int cursor=0;
        while(root.find()) {
            int before=root.start()-1;while(before>=0&&Character.isWhitespace(text.charAt(before)))before--;
            if(root.start()<cursor||before>=0&&text.charAt(before)=='.')continue;
            String path=root.group();int at=root.end();
            while(true) {
                while(at<text.length()&&Character.isWhitespace(text.charAt(at)))at++;
                if(at>=text.length())break;
                if(text.charAt(at)=='[') {
                    int close=at+1,depth=1;for(;close<text.length()&&depth>0;close++){char c=text.charAt(close);if(c=='[')depth++;else if(c==']')depth--;}
                    Integer index=evaluate(text.substring(at+1,close-1));if(index==null)break;
                    path+="["+index+"]";at=close;
                } else if(text.charAt(at)=='.') {
                    int start=at+1;while(start<text.length()&&Character.isWhitespace(text.charAt(start)))start++;
                    int end=start;while(end<text.length()&&Character.isJavaIdentifierPart(text.charAt(end)))end++;
                    String member=text.substring(start,end);
                    if(member.equals("length")&&lengths.containsKey(path)) {
                        int close=text.indexOf(')',end);if(close<0)break;
                        result.append(text,cursor,root.start()).append(lengths.get(path));cursor=close+1;break;
                    }
                    path+="."+member;at=end;
                } else break;
                String name=replaced.get(path);
                if(name!=null){result.append(text,cursor,root.start()).append(name);cursor=at;break;}
            }
        }
        return result.append(text,cursor,text.length()).toString();
    }
    private int size(String expression,String owner) {
        Integer value=evaluate(expression);
        if(value==null)throw failure("array size is not a supported constant expression: ["+expression.trim()+"] in "+owner);
        if(value<1)throw failure("array size must be positive: "+owner);
        return value;
    }
    /** Items of a comma-separated list, ignoring commas inside brackets of any kind. */
    private static List<String> split(String text) {
        List<String> result=new ArrayList<>();int depth=0,start=0;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if("([{".indexOf(c)>=0)depth++;else if(")]}".indexOf(c)>=0)depth--;
            else if(c==','&&depth==0){result.add(text.substring(start,i));start=i+1;}
        }
        result.add(text.substring(start));return result;
    }
    /** Integer constant expression over literals and the shader's {@code const int}s; null if it is anything else. */
    private Integer evaluate(String text) {
        List<String> tokens=new ArrayList<>();Matcher token=Pattern.compile("\\s*(0[xX][0-9a-fA-F]+[uU]?|\\d+[uU]?|\\w+|<<|>>|[-+*/%()])").matcher(text);
        int at=0;while(token.find()&&token.start()==at){tokens.add(token.group(1));at=token.end();}
        if(!text.substring(at).isBlank()||tokens.isEmpty())return null;
        int[] next={0};
        try {
            int value=expression(tokens,next,0);
            return next[0]==tokens.size()?value:null;
        } catch(ArithmeticException|NumberFormatException|IndexOutOfBoundsException notConstant){return null;}
    }
    private int expression(List<String> tokens,int[] at,int level) {
        if(level==3) {
            String token=tokens.get(at[0]++);
            if(token.equals("-"))return -expression(tokens,at,3);
            if(token.equals("+"))return expression(tokens,at,3);
            if(token.equals("(")) {
                int value=expression(tokens,at,0);
                if(!tokens.get(at[0]++).equals(")"))throw new NumberFormatException();
                return value;
            }
            if((token.equals("int")||token.equals("uint"))&&tokens.get(at[0]).equals("("))return expression(tokens,at,3);
            if(constants.containsKey(token))return constants.get(token);
            return Integer.decode(token.replaceAll("[uU]$",""));
        }
        int value=expression(tokens,at,level+1);
        while(at[0]<tokens.size()) {
            String operator=tokens.get(at[0]);
            if(!(level==0?operator.equals("<<")||operator.equals(">>"):level==1?operator.equals("+")||operator.equals("-"):"*/%".contains(operator)))break;
            at[0]++;int right=expression(tokens,at,level+1);
            value=switch(operator) {
                case "<<"->value<<right;case ">>"->value>>right;case "+"->Math.addExact(value,right);case "-"->Math.subtractExact(value,right);
                case "*"->Math.multiplyExact(value,right);case "/"->value/right;default->value%right;
            };
        }
        return value;
    }
}

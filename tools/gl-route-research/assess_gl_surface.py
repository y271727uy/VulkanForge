#!/usr/bin/env python3
"""Join static GL signatures to conservative source evidence, never runtime claims."""
import argparse
from collections import Counter, defaultdict
import csv
import hashlib
import json
from pathlib import Path
import re
import scan_gl_surface as scanner

REGISTRY = 'src/main/java/net/vulkanmod/integration/opengl/GlFunctionRegistry.java'
COREMOD = 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js'
MAPPINGS = 'GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json'
DISPATCH = 'net/vulkanmod/integration/opengl/GlCallsiteDispatch'
CARRIERS = ('direct', 'ldc_handle', 'invokedynamic_handle')


def load_mappings(root):
    """Validate the same bounded, static, descriptor-preserving contract as the coremod."""
    data = json.loads((Path(root) / MAPPINGS).read_text(encoding='utf-8'))
    if (not isinstance(data, dict) or set(data) != {'schema_version', 'mappings'} or
            type(data['schema_version']) not in (int, float) or data['schema_version'] != 1 or
            not isinstance(data['mappings'], list) or not data['mappings']):
        raise ValueError('invalid coremod mapping schema')
    mappings = {}
    fields = {'source_owner', 'name', 'descriptor', 'target_owner', 'target_name'}
    allowed = {
        ('org/lwjgl/opengl/GL30', 'glBindFramebuffer', '(II)V'),
        ('org/lwjgl/opengl/GL30', 'glCheckFramebufferStatus', '(I)I'),
        ('org/lwjgl/opengl/GL30C', 'glBindFramebuffer', '(II)V'),
        ('org/lwjgl/opengl/GL30C', 'glCheckFramebufferStatus', '(I)I'),
        ('org/lwjgl/opengl/GL11', 'glScissor', '(IIII)V'),
        ('org/lwjgl/opengl/GL11', 'glEnable', '(I)V'),
        ('org/lwjgl/opengl/GL11', 'glDisable', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glEnable', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glDisable', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glLogicOp', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glCreateShader', '(I)I'),
        ('org/lwjgl/opengl/GL43', 'glCreateShader', '(I)I'),
        ('org/lwjgl/opengl/GL20C', 'nglShaderSource', '(IIJJ)V'),
        ('org/lwjgl/opengl/GL20', 'glCompileShader', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glGetShaderi', '(II)I'),
        ('org/lwjgl/opengl/GL20', 'glGetShaderInfoLog', '(II)Ljava/lang/String;'),
        ('com/mojang/blaze3d/platform/GlStateManager', 'glDeleteShader', '(I)V'),
        ('com/mojang/blaze3d/platform/GlStateManager', 'glAttachShader', '(II)V'),
        ('org/lwjgl/opengl/GL20', 'glCreateProgram', '()I'),
        ('org/lwjgl/opengl/GL20', 'glLinkProgram', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glGetProgrami', '(II)I'),
        ('org/lwjgl/opengl/GL20', 'glGetProgramInfoLog', '(II)Ljava/lang/String;'),
        ('org/lwjgl/opengl/GL20', 'glUseProgram', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glDeleteProgram', '(I)V'),
        ('org/lwjgl/opengl/GL20', 'glGetUniformLocation', '(ILjava/lang/CharSequence;)I'),
        ('org/lwjgl/opengl/GL20', 'glUniform1f', '(IF)V'),
        ('org/lwjgl/opengl/GL20', 'glUniform2f', '(IFF)V'),
        ('org/lwjgl/opengl/GL20', 'glUniform3f', '(IFFF)V'),
        ('org/lwjgl/opengl/GL20', 'glUniform4f', '(IFFFF)V'),
        ('org/lwjgl/opengl/GL20', 'glUniform1i', '(II)V'),
        ('org/lwjgl/opengl/GL20', 'glUniform2i', '(III)V'),
        ('org/lwjgl/opengl/GL20', 'glUniform3i', '(IIII)V'),
        ('org/lwjgl/opengl/GL20', 'glUniform4i', '(IIIII)V'),
        ('org/lwjgl/opengl/GL20', 'glUniformMatrix2fv', '(IZLjava/nio/FloatBuffer;)V'),
        ('org/lwjgl/opengl/GL20', 'glUniformMatrix4fv', '(IZLjava/nio/FloatBuffer;)V'),
        ('org/lwjgl/opengl/GL11', 'glReadPixels', '(IIIIIILjava/nio/FloatBuffer;)V'),
        ('org/lwjgl/opengl/GL11', 'glGetIntegerv', '(ILjava/nio/IntBuffer;)V'),
    }
    for item in data['mappings']:
        if not isinstance(item, dict) or set(item) != fields or any(type(v) is not str for v in item.values()):
            raise ValueError('invalid coremod mapping fields')
        key = (item['source_owner'], item['name'], item['descriptor'])
        if (key not in allowed or item['target_owner'] != DISPATCH or
                item['target_name'] != item['name'] or key in mappings):
            raise ValueError('unsupported or duplicate coremod mapping')
        mappings[key] = item
    return mappings


def coremod_match_counts(calls, mappings):
    """Syntax evidence only: no target selection, backend, loading or execution claims."""
    candidates = Counter({carrier: 0 for carrier in CARRIERS})
    eligible = Counter({carrier: 0 for carrier in CARRIERS})
    unknown = 0
    for call in calls:
        if (call['owner'], call['name'], call['descriptor']) not in mappings:
            continue
        kind = call['kind']
        if kind == 'op_b8':
            carrier = 'direct'
        elif kind in ('ldc_handle', 'invokedynamic_handle') and call.get('handle_kind') == 6:
            carrier = kind
        else:
            continue
        interface = call.get('member_is_interface')
        if interface is True:
            continue
        candidates[carrier] += 1
        if interface is False:
            eligible[carrier] += 1
        else:
            unknown += 1
    return dict(coremod_candidate_sites=sum(candidates.values()),
                coremod_candidates_by_carrier=dict(candidates),
                coremod_syntactically_eligible_sites=sum(eligible.values()),
                coremod_syntactically_eligible_by_carrier=dict(eligible),
                coremod_interface_unknown_sites=unknown)


def family(name):
    n = name[1:] if name.startswith('ngl') else name
    if any(s in n for s in ('Framebuffer', 'Renderbuffer', 'DrawBuffer', 'ReadBuffer', 'BlitFramebuffer')):
        return 'framebuffer_render_target'
    if any(s in n for s in ('Sync', 'Fence', 'Finish', 'Flush', 'MemoryBarrier', 'TextureBarrier')):
        return 'synchronization'
    if n.startswith(('glDraw', 'glMultiDraw', 'glDispatch')): return 'draw_compute'
    if any(s in n for s in ('Shader', 'Program', 'Uniform', 'Subroutine')): return 'shader_program_uniform'
    if any(s in n for s in ('Vertex', 'Attrib')): return 'vertex_input'
    if 'Buffer' in n: return 'buffer_storage_upload'
    if any(s in n for s in ('Tex', 'Sampler', 'Image', 'PixelStore', 'ReadPixels', 'Mipmap')): return 'texture_sampler_transfer'
    if n.startswith(('glGet', 'glIs')): return 'query_capability'
    return 'state_or_other_review'


def build_assessment(inventory, root):
    if inventory['errors']: raise ValueError('refuse assessment of incomplete inventory')
    root = Path(root)
    if type(inventory.get('schema_version', 1)) is not int or inventory.get('schema_version', 1) not in (1, 2):
        raise ValueError('unsupported inventory schema')
    mappings = load_mappings(root)
    registered, unsupported = {}, {}
    for number, line in enumerate((root / REGISTRY).read_text(encoding='utf-8').splitlines(), 1):
        match = re.search(r'\b(add|registerUnsupported)\("([^"]+)"', line)
        if match:
            (registered if match[1] == 'add' else unsupported)[match[2]] = number
    evidence_sources = [REGISTRY, COREMOD, MAPPINGS,
        'build.gradle',
        'src/main/java/net/vulkanmod/mixin/MixinPlugin.java',
        'GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlRedirectLaunchState.java',
        'GLRedirectService/build.gradle',
        'GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCallsiteDispatch.java',
        'src/main/resources/vulkanmod.mixins.json',
        'src/main/java/net/vulkanmod/gl/VkGlBuffer.java',
        'src/main/java/net/vulkanmod/gl/VkGlShader.java',
        'src/main/java/net/vulkanmod/gl/VkGlProgram.java',
        'src/main/java/net/vulkanmod/integration/opengl/GlCompatRuntime.java',
        'src/main/java/net/vulkanmod/integration/opengl/GlCompatFunctions.java',
        'src/main/java/net/vulkanmod/integration/opengl/GlCompatQueries.java',
        'src/main/java/net/vulkanmod/integration/opengl/SemanticGlProviderStrings.java',
        'src/main/java/net/vulkanmod/integration/modernui/ModernUiBridge.java',
        'src/main/java/net/vulkanmod/integration/flywheel/FlywheelBackendPolicy.java',
        'src/main/java/net/vulkanmod/gpu/RenderPass.java',
        'src/main/java/net/vulkanmod/gpu/RenderPipeline.java',
        'src/main/java/net/vulkanmod/gpu/CommandEncoder.java',
        'src/main/java/net/vulkanmod/gpu/vulkan/VkCustomPipeline.java',
        'src/main/java/net/vulkanmod/integration/OpenGlOnlyMixinGate.java',
        'src/main/java/net/vulkanmod/integration/embeddium/EmbeddiumRendererToggle.java',
        'src/main/java/net/vulkanmod/mixin/compatibility/oculus/OculusMixin.java',
        'src/main/java/net/vulkanmod/mixin/compatibility/modernui/ModernUiManagerMixin.java',
        'tools/gl-route-research/scan_gl_surface.py',
        'tools/gl-route-research/assess_gl_surface.py',
        'tools/gl-route-research/test_scan_gl_surface.py']
    mixin_names = defaultdict(list)
    for path in sorted((root / 'src/main/java/net/vulkanmod/mixin/compatibility/gl').glob('*.java')):
        evidence_sources.append(path.relative_to(root).as_posix())
        text = path.read_text(encoding='utf-8')
        owner = re.search(r'@Mixin\((\w+)\.class\)', text)
        if not owner: continue
        for number, line in enumerate(text.splitlines(), 1):
            match = re.search(r'public static [\w<>?]+ (\w+)\(', line)
            if match:
                mixin_names[(owner[1], match[1])].append(dict(path=path.relative_to(root).as_posix(), line=number))
    sites = defaultdict(list)
    for call in inventory['calls']:
        if call['category'] in ('gl_call', 'gl_wrapper_call'): sites[(call['owner'], call['name'], call['descriptor'])].append(call)
    signatures = []
    for item in scanner.summarize(inventory):
        if item['category'] not in ('gl_call', 'gl_wrapper_call'): continue
        item = dict(item)
        name = item['name']
        native_name = name[1:] if name.startswith('ngl') else name
        if native_name in registered:
            hint, line = 'registered_native_name_only_semantics_partial_or_unverified', registered[native_name]
        elif native_name in unsupported:
            hint, line = 'explicitly_unsupported_native_name', unsupported[native_name]
        else:
            hint, line = 'native_name_not_registered', None
        calls = sites[(item['owner'], name, item['descriptor'])]
        counts = coremod_match_counts(calls, mappings)
        item.update(family=family(name), semantic_status='requires_manual_contract_review_not_runtime_validated',
                    native_name=native_name, provider_hint=hint, registry_source=REGISTRY if line else None,
                    registry_line=line, mixin_owner_name_hints=mixin_names.get((item['owner'].rsplit('/',1)[-1],name), []),
                    **counts,
                    examples=[{k:c[k] for k in ('archive','entry','caller_method','caller_descriptor','offset','line','kind','member_is_interface','handle_kind') if k in c} for c in calls[:3]])
        signatures.append(item)
    samples = []
    for archive in inventory['archives']:
        if archive['parent'] is not None: continue
        identity = archive['archive']
        scope = [a for a in inventory['archives'] if a['archive'].split('!/',1)[0] == identity]
        calls = [c for c in inventory['calls'] if c['archive'].split('!/',1)[0] == identity]
        gl = [c for c in calls if c['category'] == 'gl_call']
        samples.append(dict(archive=identity, sha256=archive['sha256'],
           forge_mods=archive['metadata'].get('forge_mods',[]), fabric=archive['metadata'].get('fabric'),
           manifest=archive['metadata'].get('manifest',{}), classes=sum(a['classes'] for a in scope),
           archive_count=len(scope), category_callsites=dict(sorted(Counter(c['category'] for c in calls).items())),
           gl_callsites=len(gl), gl_signatures=len({(c['owner'],c['name'],c['descriptor']) for c in gl}),
           families=dict(sorted(Counter(family(c['name']) for c in gl).items()))))
    return dict(schema_version=2, scope='static_inventory_and_name_hints_not_semantic_coverage',
       inventory_schema_version=inventory.get('schema_version', 1),
       class_selection_complete=inventory.get('class_selection_complete', False),
       caveats=['Nested versions under Create and standalone Flywheel are separate samples, not independent engine wins.',
                'class_selection_complete only means no skipped MR entries; errors must also be empty. False/missing means runtime class selection was not fully inventoried.',
                'Provider and Mixin matches are NAME hints only; Java descriptors and native signatures differ.',
                'No sample is certified compatible by this assessment.',
                'coremod eligibility does not mean enabled, targeted, correctly linked, executed or rendered.',
                 'Missing member_is_interface evidence is candidate/interface_unknown, never exact eligibility.',
                 'Bootstrap handles and ConstantDynamic internals are not transformable carriers; condy inventory is incomplete.'],
       source_hashes={p:hashlib.sha256((root/p).read_bytes()).hexdigest() for p in sorted(evidence_sources)},
       summary=dict(top_level_samples=len(samples), archives=len(inventory['archives']),
          classes=sum(a['classes'] for a in inventory['archives']), inventory_records=len(inventory['calls']),
          categories=dict(sorted(Counter(c['category'] for c in inventory['calls']).items())),
          gl_callsites=sum(s['gl_callsites'] for s in samples), gl_signatures=len(signatures),
          samples_with_gl=sum(bool(s['gl_callsites']) for s in samples), errors=len(inventory['errors'])),
       samples=samples,
       archives=[dict(archive=a['archive'],parent=a['parent'],sha256=a['sha256'],bytes=a['bytes'],classes=a['classes'],
                      metadata=a.get('metadata',{}),multi_release_entries=a['multi_release_entries'],
                      shader_resources=a['shader_resources'],native_resources=a['native_resources']) for a in inventory['archives']],
       signatures=signatures)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--inventory',type=Path,default=Path('build/gl-route-research/inventory.json'))
    parser.add_argument('--out',type=Path,default=Path('build/gl-route-research/assessment'))
    parser.add_argument('--root',type=Path,default=Path('.'))
    args=parser.parse_args()
    result=build_assessment(json.loads(args.inventory.read_text(encoding='utf-8')), args.root)
    args.out.mkdir(parents=True,exist_ok=True)
    (args.out/'coverage.json').write_text(json.dumps(result,ensure_ascii=False,indent=2,sort_keys=True)+'\n',encoding='utf-8')
    columns=('owner','name','descriptor','family','callsites','sample_count','provider_hint','coremod_candidate_sites','coremod_syntactically_eligible_sites','coremod_interface_unknown_sites','samples')
    with (args.out/'coverage.csv').open('w',encoding='utf-8-sig',newline='') as stream:
        writer=csv.DictWriter(stream,fieldnames=columns,extrasaction='ignore'); writer.writeheader()
        writer.writerows(dict(s,samples=';'.join(s['samples'])) for s in result['signatures'])
    print(json.dumps(result['summary'],sort_keys=True))

if __name__=='__main__': main()

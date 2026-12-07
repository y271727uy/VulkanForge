# GL route research tools

Offline inventory only. Scanned mods are never loaded or executed. Python 3.11+ standard library; JDK 17 is used only to compile isolated test fixtures, not to build the project.

```powershell
python tools/gl-route-research/test_scan_gl_surface.py
python tools/gl-route-research/scan_gl_surface.py --input libs --out build/gl-route-research
python tools/gl-route-research/assess_gl_surface.py --out build/gl-route-research/assessment
```

Outputs: `inventory.json` (archive SHA-256, metadata, nested provenance, exact call sites), `signatures.json` and `signatures.csv` (owner/name/JVM descriptor grouping). No generated timestamps or environment-dependent absolute paths for workspace inputs (original manifest timestamps are preserved). A nonzero exit means errors were recorded; do not treat a partial scan as complete. `class_selection_complete=false` additionally marks skipped multi-release entries, even if parsing errors are zero.

The assessment tool writes `coverage.json`/`coverage.csv`, with source hashes, sample summaries and exact GL signatures plus up to three call examples. Provider/Mixin matches are **name-only hints**, not Java/native signature validation or semantic coverage. Unregistered aliases may still have another adapter; registered names may have only partial semantics. Every signature remains manually unverified, never certified supported. The checked-in report snapshot can be regenerated with `--out docs/reports/gl-route-research`; raw full inventory stays under build.

Budget defaults: 128 MiB per archive/class entry, 1 GiB shared decompressed input including metadata, nesting depth 6, 512 archives, 500,000 ZIP entries, 200,000 classified reference records. Depth and byte limits are checked before reading entries; references are checked as emitted. The ZIP central directory is still parsed by Python first, so this is not a general-purpose hostile archive service.

The scanner parses JVM constant pools, Code instructions and BootstrapMethods. It inventories GL/GLC/GLES/extension calls, capability fields, GLFW calls, function-resolution and JNI entry points, invokedynamic/constant handles and reflection review sites. It recursively scans nested jars in memory, does not extract files, and limits entry size, total uncompressed work and nesting depth. Multi-release versioned classes are counted but deliberately excluded (not selected for a JVM); this is a documented blind spot. Shader resource paths and native library paths are listed, not interpreted as successful backend support.

Static appearance is NOT runtime execution/frequency, reachability, semantic compatibility or performance evidence. Reflection, computed native addresses, native libraries and ConstantDynamic require manual review. Constant-pool reference hints are not call sites. Resource state, formats, enums, buffer targets and synchronization require source/bytecode analysis. Duplicate ZIP entries, malformed class data and limit violations are reported. This is a bounded research parser, not a bytecode verifier or hostile archive service.

Inventory schema v2 adds `member_is_interface` to member-reference records; handle records retain `handle_kind`. Assessment schema v2 reads the production `vulkanmod_gl_redirect_mappings.json` and hashes it as evidence. It separates direct, LDC-handle and indy-argument-handle candidates from exact syntactic eligibility. Interface references, non-static handles and bootstrap handles are not eligible. Old v1 inventories without interface evidence remain candidates (`coremod_interface_unknown_sites`), never exact matches. These are syntax counts, not selected/enabled/transformed/executed/rendered counts.

The LDLib/SDM profile audits the original six LDLib shader/program/uniform and scene classes, not an independent fixture. The inspected SDM version has no direct GL calls and is an MC rendering interoperability regression (expected zero coremod rewrites). MUI/Create-specific implementations remain unchanged; neither library is certified compatible merely by this inventory.

The approved source mapping now contains 34 exact signatures, including exact GL11 enable/disable state calls, shader-create handles, pointer shader source, shader/program/uniform methods, depth/query and two exact GlStateManager attach/delete source aliases. The scanner records these two MC source aliases separately as `gl_wrapper_call`; this does not allow Minecraft target transformation or broadly claim MC wrapper coverage. The shared mapping and JS/Python validators remain exact-owner/name/descriptor bounded lists. Native shader/program semantics and real UI execution require their own tests; static mapping counts never prove compilation/linking/drawing success.

Use a separate output directory for new inventories/assessments; do not overwrite the historical checked-in evidence snapshot merely to refresh source hashes. See the repository research report for capability assessment and follow-up validation gates. Do not copy the scan inventory into runtime capability advertisement.

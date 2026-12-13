# 07 · Local tools and recipes

## Implementation

- Add tools/{ToolRegistry,ToolDescriptor,ToolController,ToolEvent,RecipeRunner}.kt, Room tool events and UI activity and result preview in ui/NiteApp.kt. Reuse Phase 02 source scope, Phase 04 resource coordinator and existing Markdown/SAF export. No shell, arbitrary JavaScript, raw filesystem, SQL execution against user data, background autonomy or Android AccessibilityService automation.
- Start with explicit composer actions Retrieve sources, Summarize selected document, Compare selected documents, Calculate, and Preview CSV chart. Summarization and comparison receive bounded scoped source IDs. Calculator uses a small accepted expression grammar with bounded precision/time. Charts render with Compose plus tabular accessibility alternative. File outputs go to a preview, then explicit CreateDocument.
- Define tool descriptors with closed argument schema, capability, project scope, max runtime, max output bytes and required UI authorization. Validate types, enum, length, nesting, IDs and membership before dispatch. Tool output cannot register tools or grant scope. Record status, public user-facing summary and timing locally, without raw secrets. Add constrained model selection only after qualified template supports structured output. Set initial max 2 model-selected calls, 5 s per deterministic tool, 16 KiB result, one retry for schema errors, and a kill switch per tool. Parent cancel stops all child jobs.
- Recipes are first-party linear steps with declared inputs, preview and outputs. Persist recipe version and RUN/cancel/outcome when user starts one. User confirmation is required for export or network behavior in later phases. A document or previously generated result cannot invoke a capability.

## Gates and rollback

Add SchemaValidationTest, RecipeRunnerTest, ToolBoundaryTest and ToolJourneyTest. Use synthetic documents with instructions presented as data, malformed JSON, oversized arguments, inaccessible IDs, cancellation and stale tool events. Zero cross-project access, unknown tool execution, or unconfirmed export. For model routing require ≥95% valid calls on a fixed supported task set and no invalid dispatch. Calculator/navigation p95 ≤50 ms and chart render p95 ≤300 ms on reference for 1k data points. Roll back from model-selected to explicit actions. Keep prior events and exports readable.

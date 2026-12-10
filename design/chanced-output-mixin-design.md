# GTLite: count trials, not recipe objects

**Decision.** Keep the chance algorithm in Kotlin. Give each *runtime* chanced entry a unit ingredient and a trial count; change two calls inside `RecipeBuilder.append`, two calls to `roll` inside `Recipe`, and three reads in maximum-output views. No recipe-wide field, side table, cancellation, overwrite, synthetic lambda name or injection into the machine tick. This is a source-checked **design**, not a tested patch. Limit the first release to known GT builders, pure tier-boost functions, built-in OR and the usual trim-before-append machine pipeline. Don’t claim arbitrary modded pipelines are compatible.

## Baseline and failure

`c5c0261b` is the pinned prototype. The working tree is *not* that commit: it already experiments with per-entry classes, uncapped binomial sampling, three cancellable maximum-output hooks and a constructor chance-logic fix. None of those changes were made for this proposal. Bench `bc1fdb34` exercises the **capped** prototype. Its supplied 11.178 vs 11.184 mean at N=16, ≈0.5 µs at 2×10⁸ and 71–114 µs near the cap do not validate a new sampler or total machine-start latency.

Reference `GregTech` at `52c04cd7b`: [append and the two helpers](../GregTech/src/main/java/gregtech/api/recipes/RecipeBuilder.java#L797-L894); [item roll and merge](../GregTech/src/main/java/gregtech/api/recipes/Recipe.java#L466-L496); [fluid roll and merge](../GregTech/src/main/java/gregtech/api/recipes/Recipe.java#L661-L687). Let E be the number of distinct *source entries*, not item types. Building E×N objects and rolling them dominates even if everything fits one tank. Item insertion scans prior result stacks and is worst-case quadratic in successful expanded entries. With counted trials GT sees at most E successes to merge (O(E²), **not** O(N²)); deterministic outputs stay GT’s responsibility.

## Annotation audit

| Pinned prototype | Proposed equivalent / disposition | Softer? |
|---|---|---|
| `@Redirect` on static multiply inside append | `@WrapOperation`, always delegate for representable products | Yes: redirect is exclusive/non-compliant; wrappers compose on delegate paths |
| `@Inject(HEAD,cancellable=true)` on public `chancedOutputsMultiply(Recipe,int):void` | Wrap its one virtual invocation inside append. No return value exists to modify. | Yes: direct unrelated callers unchanged; **direct callers with compact sources are unsupported** until audited |
| `@Inject(HEAD,cancellable=true)` ×2 on result methods | Wrap each typed call to `ChancedOutputList.roll`; plain/non-OR uses `original.call` | Yes: leave deterministic copies, null handling, merge and downstream hooks in GT |
| `@Inject(TAIL)` on `Recipe.copy():Recipe` | If retaining duck, `@ModifyReturnValue(RETURN)` would decorate returned recipe. Delete instead. | Yes: entries already passed through |
| `@Inject(TAIL)` on `RecipeBuilder.build():ValidationResult` | If retaining duck, `@ModifyReturnValue(RETURN)` with null/status guard. Delete instead. | Yes: no incomplete coverage from last-return-only TAIL |
| `@Inject(TAIL)` on `<init>(Recipe,RecipeMap):void` | Constructor cannot return a modified builder; TAIL was reasonable only for post-initialization transfer. Delete metadata transfer. | Yes: no transfer |
| Existing non-cancellable `@Inject(HEAD)` on build for `EUt==0` | Leave existing unrelated policy isolated. It mutates state **before** validation/recipe construction; changing returned recipe is too late. | Unchanged; not part of chance fix |
| `@Unique` state/helper, duck methods; `@Shadow`, `@Final` | Remove recipe/builder multiplier and duck; public builder bulk-add suffices. Shadow only destination logic fields if needed for eligibility; no public getters in reference. `@Final` only documents existing target finality. | Less coupling; these are structural annotations, not interceptors |
| `@Mixin(remap=false)`, `@At(INVOKE/HEAD/TAIL)` | `@Mixin` identifies GT target; `@At(INVOKE)` required by Extras to identify delegated bytecode; neither is an alternative injector. | Necessary infrastructure |
| Dirty tree only: HEAD cancels on three `getAll*Outputs`; build HEAD expands for late non-OR; constructor TAIL copies logic | Prefer point reads below; do not mix repeated full expansions with unrelated EUt. Constructor inheritance is a separate GT logic bug; if required for all recipes, fix upstream/test separately. | Narrower, subject to eligibility gates below |

[House wrap example](../src/main/java/gregtechlite/gtlitecore/mixins/gregtech/MixinBaseFilterContainer.java#L26-L34) gives target, receiver, arguments, `Operation` last; [house return example](../src/main/java/gregtechlite/gtlitecore/mixins/gregtech/MixinMultiblockRecipeLogic.java#L190-L203) preserves upstream value. Do not mechanically adopt a wrap that never delegates: other wrappers downstream would still be skipped. `@ModifyVariable` is core Mixin, not Extras. No local or ordinal needed here.

## Proposed hooks (Java 8 sketches)

All classes use `@Mixin(value=…class, remap=false)` and instance handlers. Constants below stand for compile-time string literals. Use explicit `require=1,allow=1` **per method**; smoke test actual release bytecode. Wrong count/descriptor should fail initialization, not disable one half of the representation. `Batch` denotes Kotlin `@JvmStatic` helpers described below.

```java
static final String B="Lgregtech/api/recipes/RecipeBuilder;", R="Lgregtech/api/recipes/Recipe;",
  M="Lgregtech/api/recipes/RecipeMap;", L="Ljava/util/List;",
  C="Lgregtech/api/recipes/chance/output/ChancedOutputList;",
  F="Lgregtech/api/recipes/chance/boost/ChanceBoostFunction;",
  A="append("+R+"IZ)"+B, ROLL=C+"roll("+F+"II)"+L;
// In MixinRecipeBuilder: virtual call has a receiver even though target return is void.
@Shadow protected ChancedOutputLogic chancedOutputLogic, chancedFluidOutputLogic;
@WrapOperation(method=A,at=@At(value="INVOKE",target=B+"chancedOutputsMultiply("+R+"I)V"),require=1,allow=1)
private void gtlitecore$trials(RecipeBuilder<?> b, Recipe r, int n, Operation<Void> next) {
    if (!Batch.eligible(b,r,n,chancedOutputLogic,chancedFluidOutputLogic)) {
        Batch.requirePlain(r); // fail before silently rolling an unsupported counted source as one trial
        next.call(b,r,n); return;
    }
    b.chancedOutputs(Batch.itemEntries(r,n));
    b.chancedFluidOutputs(Batch.fluidEntries(r,n));
}
// Static invoked target: NO builder receiver in handler. Independent arithmetic fix.
@WrapOperation(method=A,at=@At(value="INVOKE",target=B+"multiplyInputsAndOutputs("+L+L+L+L+R+"I)V"),require=1,allow=1)
private void gtlitecore$amounts(List<GTRecipeInput> i,List<GTRecipeInput> f,List<ItemStack> o,
        List<FluidStack> q,Recipe r,int n,Operation<Void> next) {
    if (n<=1 || Batch.productsFit(r,n)) { next.call(i,f,o,q,r,n); return; }
    Batch.appendSaturatedAmounts(i,f,o,q,r,n);
}
// In MixinRecipe, not RecipeBuilder:
@WrapOperation(method="getResultItemOutputs(II"+M+")"+L,at=@At(value="INVOKE",target=ROLL),require=1,allow=1)
private List<ChancedItemOutput> gtlitecore$items(ChancedOutputList<ItemStack,ChancedItemOutput> a,
        ChanceBoostFunction f,int rt,int mt,Operation<List<ChancedItemOutput>> next) {
    if (!Batch.counted(a)) return next.call(a,f,rt,mt);
    return Batch.rollItems(a,f,rt,mt);
}
@WrapOperation(method="getResultFluidOutputs(II"+M+")"+L,at=@At(value="INVOKE",target=ROLL),require=1,allow=1)
private List<ChancedFluidOutput> gtlitecore$fluids(ChancedOutputList<FluidStack,ChancedFluidOutput> a,
        ChanceBoostFunction f,int rt,int mt,Operation<List<ChancedFluidOutput>> next) {
    if (!Batch.counted(a)) return next.call(a,f,rt,mt);
    return Batch.rollFluids(a,f,rt,mt);
}
```

**Three maximum-output reads.** Each GT loop calls inherited generic `getIngredient()` then casts and copies. Wrap the getter, not `List.add` (often multiple sites) nor a result list with assumed indices. `getIngredient()` erases to Object; the symbolic owner in javac output is normally the statically typed subclass. Verify constant-pool owner by disassembly of the shipped classes before committing; do not guess a `ItemStack` return descriptor. Declare the first handler independently in both Recipe and RecipeBuilder mixins; second only in Recipe (no builder fluid view).

```java
// MixinRecipe AND MixinRecipeBuilder -> 2 sites
@WrapOperation(method="getAllItemOutputs()Ljava/util/List;",at=@At(value="INVOKE",
 target="Lgregtech/api/recipes/chance/output/impl/ChancedItemOutput;getIngredient()Ljava/lang/Object;"),require=1,allow=1)
private Object gtlitecore$possibleItem(ChancedItemOutput e,Operation<Object> next) {
    ItemStack item=(ItemStack)next.call(e);
    if (!(e instanceof CountedItem)) return item;
    ItemStack copy=item.copy(); copy.setCount(Batch.sat(item.getCount(),((CountedItem)e).getTrials())); return copy;
}
// MixinRecipe -> 1 site
@WrapOperation(method="getAllFluidOutputs()Ljava/util/List;",at=@At(value="INVOKE",
 target="Lgregtech/api/recipes/chance/output/impl/ChancedFluidOutput;getIngredient()Ljava/lang/Object;"),require=1,allow=1)
private Object gtlitecore$possibleFluid(ChancedFluidOutput e,Operation<Object> next) {
    FluidStack fluid=(FluidStack)next.call(e);
    if (!(e instanceof CountedFluid)) return fluid;
    FluidStack copy=fluid.copy(); copy.amount=Batch.sat(copy.amount,((CountedFluid)e).getTrials()); return copy;
}
```

### Kotlin contracts behind the hooks

```kotlin
class CountedItem(unit: ItemStack, chance: Int, boost: Int, val trials: Int) :
    ChancedItemOutput(unit, chance, boost) {
    override fun copy() = CountedItem(ingredient.copy(), chance, chanceBoost, trials)
}
class CountedFluid(unit: FluidStack, chance: Int, boost: Int, val trials: Int) :
    ChancedFluidOutput(unit, chance, boost) {
    override fun copy() = CountedFluid(ingredient.copy(), chance, chanceBoost, trials)
}
fun sat(unit: Int, n: Int) = (unit.toLong()*n).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
fun itemEntries(r: Recipe,n: Int) = r.chancedOutputs.chancedEntries.map { e ->
    CountedItem(e.ingredient.copy(), e.chance, e.chanceBoost,
        Math.multiplyExact((e as? CountedItem)?.trials ?: 1, n))
} // fluidEntries identical with CountedFluid and r.chancedFluidOutputs.
fun successes(e: ChancedOutput<*>, trials: Int, f: ChanceBoostFunction, rt: Int, mt: Int): Int {
    val chance = ChancedOutputLogic.getChance(e, f, rt, mt)
    return if (trials == 1) (if (ChancedOutputLogic.passesChance(chance)) 1 else 0)
           else ChancedOutputSampler.binomialSuccesses(trials, chance)
}
```

`eligible`: n>1 (or n=1 with an already counted source; retain its trials); at least one entry; both **nonempty** channels have exact built-in OR on source and destination, plain known entry classes or our own, valid unit size/chance; receiver an audited runtime builder with stock multiplication/bulk-add behavior and stable OR until build. Validate final boost function at roll, or establish it from the map before compaction. Unknown custom type, side-effectful boost or subclass override is not safely batchable; leave ordinary sources to `next` rather than replacing their override. A destination that permits later `.chancedOutputLogic(AND)` must not opt in. On counted lists assert OR and supported boost, **never delegate a counted entry to stock XOR/AND**. Document accepted temporary-recipe ownership. A practically unbounded unsupported GT expansion is not a safe fallback at 2×10⁸: bound parallel *before selection*, or reject that machine configuration; don't silently reinterpret logic. Nested `Math.multiplyExact` is a deliberate limit, not an int wrap: preflight logical trial products with long and constrain selection or implement a long-n sampler.

`rollItems` walks original entry order; compute successes per entry, skip zero, copy unit ingredient, scale count with `sat`, return ordinary chanced entries with scaled ingredients and original chance/boost; return null when empty. Do not reroll scaled entries. `rollFluids` likewise, but GT’s subsequent merge adds `int` amounts and compares **fluid identity only**, not tags. Aggregate positive successes by that same identity in first-success order, keeping first stack/tag, and saturating the sum using long *before* giving one result per identity to GT. If pack wants distinct tagged fluids this is an explicit GT policy change, not a speed fix. Match effective probability exactly: <=0 gives 0, 1…9998 gives `(chance+1)/10000`, >=9999 gives 1. Equivalence is in distribution, not RNG consumption or seeded worlds. A stateful boost computed once instead of N times is not equivalent. Use uncapped binomial by default (the dirty tree offers a candidate); cap=4096 changes even guaranteed outputs and cannot be inferred from `canVoid`. Include only behind explicit intentional legacy policy.

`productsFit`: long multiplication for consumable item/fluid inputs and deterministic outputs. Exceptional helper mirrors GT: append non-consumables unchanged; `copyWithAmount(sat(amount,n))` for each consumable; copy deterministic item/fluid, set saturated count/amount; never mutate templates. Saturation prevents negative int results, **is not proof that sufficient inputs exist**. Do not admit a non-void machine whose true amount exceeds representable capacity, or silently use fewer inputs for the same output. Detect infeasible requested parallels during selection. This hook does not fix `duration`, EUt, builder `parallel` or unrelated integer maps.

### Compatibility boundaries and ship gates

* `copy()` reuses the chanced lists; bulk add calls virtual `copy()`. Both entry overrides are essential. Machine trims source types *before* multiplying; `trimRecipeOutputs` subsets by **list positions**, not trial weights. Trimming `[A×8,B×8]` to 2 after batching is **not** equivalent to keeping first two entries of `[A,A,…,B,…]`. Disallow post-compact finite trim in the audited first-release pipelines, or implement weighted-prefix trim in both item/fluid selection methods before enabling them. A partially kept entry needs a new count; trim=-1 and pre-trim require no hook. Builder(recipe,map) in this reference defaults output logic to OR; do not call that faithful non-OR propagation. Test original vs trimmed logic and isolate a separate repair rather than blessing that behavior.
* Mixed recipes: A×2 then B×7 needs `(2,7)`, not one multiplier of 14 or 9. Nested append by 3 yields `(6,21)`. Plain n=1 calls GT, ordinary chance lists and JEI-registered recipe objects remain untouched. Never register transient entries in a recipe map; probe JEI, scripting and HUD that might inspect last runtime recipe. Direct users of `ChancedOutputList.roll` on a counted runtime list are outside this narrowed contract; if exposed, choose the generic list strategy below.
* Worst-case views must contain deterministic plus **all N possible** units, without drawing RNG. The three wrappers preserve the list shapes per source entry; they cannot fix downstream duplicate-key addition overflow. Preflight sum of worst-case deterministic + chanced amounts by exact downstream equivalence key in long. For non-void exact-delivery support require totals ≤ `Int.MAX_VALUE` and actual storage sufficient, else lower parallel/refuse before consumption. Incremental APPEND_ITEMS uses additional int products/sums: prove those representable too, or exclude that machine path. Fluid parallel limiter reads `getFluidOutputs()` only; final `AbstractRecipeLogic` uses `getAllFluidOutputs()` before accepting. Confirm rejection rather than input loss; do not promise optimal fluid parallel selection. Voiding bypasses relevant capacity checks, not roll semantics; permit explicit representational saturation only under a documented pack policy.
* An oversized transient ItemStack is not guaranteed to survive every output handler or MC 1.12 byte-count NBT path. Test inventory/AE output, machine queue and save/reload; if a path serializes via byte Count or cannot split bulk output, restrict it or implement a separate quantity-aware output adapter. Expanding all counts into normal stacks is not an acceptable implicit fix at 2×10⁸.

## Alternatives and softness ranking

1. **Value reads in `Recipe[Builder].getAllItemOutputs():List`, `Recipe.getAllFluidOutputs():List`**: delegating getter wraps preserve other decorators and GT control flow. Exact single member invocation lost/duplicated → loud failure. Silent risk: new second capacity path, new definition of maximum, changed key strategy; integration tests required.
2. **Calls inside `Recipe.getResult{Item,Fluid}Outputs(int,int,RecipeMap):List`**: roll wraps stay inside the relevant consumer, no local capture and no deterministic-output rewrite. Call removed → loud; new algorithm behind same descriptor → review semantics, particularly fluid merge. `@ModifyReturnValue` on result or `@ModifyExpressionValue` on roll executes the original expensive roll/merge first, or has already consumed RNG; neither supplies missing multiplicities.
3. **`RecipeBuilder.append(Recipe,int,boolean):RecipeBuilder`** wrapping each helper: shared by standard multiply and append paths, insensitive to ordinary rearrangement; less compatible on compact/overflow branch because intercepted original not called. Missing or duplicated call → loud. A new parallel caller bypassing append or a subclass override → silent, hence call graph and upgrade tests. Whole append `@ModifyReturnValue` is too late to avoid N allocations; method-wide cancellable HEAD would duplicate EUt/duration/property merging.
4. **Generic strategy alternative**: `@WrapOperation` in `ChancedOutputList.roll(ChanceBoostFunction,int,int):List` around `ChancedOutputLogic.roll(List,ChanceBoostFunction,int,int):List` gives one hook instead of two, covers direct `list.roll` users. However generic `T` can be any addon type; replacing T with base item/fluid entries violates APIs expecting original selected entries. Only prefer with an upstream first-class quantity-return contract. A flag alone tells neither how many trials per entry nor how many units succeeded.
5. **Higher level**: `ParallelLogic.getMultipliedParallelRecipe` is **not a reference method**. Actual `IParallelableRecipeLogic.findMultipliedParallelRecipe(RecipeMap,Recipe,IItemHandlerModifiable,IMultipleTankHandler,IItemHandlerModifiable,IMultipleTankHandler,int,long,IVoidable):RecipeBuilder` delegates to `ParallelLogic.doParallelRecipes(Recipe,RecipeMap,<same handlers>,int,long,IVoidable):RecipeBuilder`. Wrapping `RecipeBuilder.append(Recipe,int,boolean)` inside doParallelRecipes misses APPEND_ITEMS and sub-tick/direct append; wrapping the static helper in the interface misses interface overrides. `@ModifyReturnValue` on either is too late. Replacing them copies inventory, voltage and invalidation logic. No injection there for the count transformation; independent admission limits may be needed.
6. **Metadata alternatives**: a hidden `RecipePropertyStorage` property via `RecipeBuilder.applyProperty`/`build():ValidationResult` and `Recipe.copy():Recipe` would avoid a duck, but append iterates properties via `applyPropertyCT(key,value)`: recognition, duplicate keys, persistence/JEI, mixed-entry alignment and trimming need extra policy. A recipe field plus accessor instead of duck still needs copy/build/ctor transfers; weak side table requires identity, reference queue and lifecycle/copy handling (`WeakHashMap` uses equality; strong `IdentityHashMap` leaks runtime recipes). Neither represents heterogeneous repeated appends with a single scalar.

## Ranked release risks and verification

| Priority | Risk | Release evidence required |
|---|---|---|
| 1 | Input/capacity overflow, queued bulk NBT truncation, tagged fluid merge | Exact per-key accounting, refusal before consumption, blocked vs void validation, save/reload round trip |
| 2 | Silent loss of trial metadata or logic on trim/re-append/late logic changes | Copy and mixed/nested append tests; prove finite post-trim absent or implement weighted prefix; reject unsupported counted inputs |
| 3 | Cap, chance boundary or boost changes distribution | Seeded independent reference Bernoulli loop. For n=1,16,4096,2×10⁸ cover zero,1,4999,9998,9999,10000 and tier boosts. Compare exact small-n PMF, variance, tails and independent-entry covariance with declared confidence/multiple-test bounds; distinguish censored from exact outcomes. Guaranteed uncapped n>4096 must yield n |
| 4 | Other wrap chain/subclass bypass; fragile compile-time selector | MixinBooter startup with debug export, inspect owner/descriptors and one match per method; second wrapper fixture confirms original once on plain/representable paths; ensure target config is required. Test release artifact, not just reference source |
| 5 | Sampling fast but full machine still allocates/loops | Port `BudgetedOutputBench`/`ChancedMixinVerifyBench` from `test/chanced-parallel-bench` (`bc1fdb34`) in separate worktree; compare old cap vs new exact output, count metadata, allocations and build/roll/merge/insert separately. Warm JVM, report median/p95 with parallel=1 baseline, high N, sparse, p≈½, near cap and repeated keys. Do not run huge vanilla expansion without heap/time guards |

In game: identical map recipe on ordinary and sub-tick multiblocks with both chanced channels, deterministic byproducts, duplicate item/NBT keys, two tagged same-fluid outputs, full/barely sufficient/empty output hatches. Check inventory and energy deltas, delay/full rejection, void items only vs fluids only, deterministic outputs, JEI count and reloaded pending results. Repeat AND, XOR, NONE and mixed OR/non-OR at **bounded** parallel for exact ordering, not merely means. Test n=1 preserves unmodified object shapes and original call/RNG behavior. No benchmarks or machine tests have been run for these sketches.

## Upstream exit

Propose trial count (default 1) on upstream chance-entry API, native weighted OR and quantity/capacity views with specified copy/trim and overflow semantics; keep arbitrary logic fallback explicit. Once the **minimum supported GT build** implements these contracts, run the same distribution/lifecycle/handler suite against upstream alone. Remove chance entries/sampler and these hooks atomically from the GT MixinBooter config, or version-gate the entire compatibility bundle while supporting both versions. Never stack two multiplicity implementations. Keep unrelated EUt fix, and keep conditional deterministic arithmetic protection until upstream fixes that separately.

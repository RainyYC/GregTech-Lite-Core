package gregtechlite.gtlitecore.core.debug

import gregtech.api.GTValues
import gregtech.api.recipes.Recipe
import gregtech.api.recipes.RecipeMap
import gregtechlite.gtlitecore.api.LOGGER
import gregtechlite.gtlitecore.api.recipe.ChancedOutputBatches
import gregtechlite.gtlitecore.api.recipe.GTLiteRecipeMaps

/** Dev-only verification for the counted-trial chanced output mixins. */
object TrialsMixinVerifyBench
{
    fun run()
    {
        val map = GTLiteRecipeMaps.MOB_COLLECTING_RECIPES
        val recipe = map.recipeList.maxByOrNull { it.chancedOutputs.chancedEntries.size }
            ?.takeIf { it.chancedOutputs.chancedEntries.isNotEmpty() }
            ?: run { LOGGER.warn("VERIFY trials: no recipe"); return }
        LOGGER.info("VERIFY trials: entries={} chances={}", recipe.chancedOutputs.chancedEntries.size,
                recipe.chancedOutputs.chancedEntries.map { it.chance })

        val base = multiply(map, recipe, 1)
        LOGGER.info("VERIFY trials par=1 entries={} trials={}",
                base.chancedOutputs.chancedEntries.size,
                base.chancedOutputs.chancedEntries.map { ChancedOutputBatches.trialsOf(it) })

        val parallel = 16
        val batched = multiply(map, recipe, parallel)
        LOGGER.info("VERIFY trials par={} entries={} trials={} maxView={}",
                parallel, batched.chancedOutputs.chancedEntries.size,
                batched.chancedOutputs.chancedEntries.map { ChancedOutputBatches.trialsOf(it) },
                batched.allItemOutputs.map { it.count })

        val samples = 4000
        var total = 0L
        val started = System.nanoTime()
        repeat(samples)
        {
            for (stack in batched.getResultItemOutputs(3, 3, map)) total += stack.count.toLong()
        }
        val mean = total.toDouble() / samples
        var reference = 0L
        repeat(samples)
        {
            for (entry in recipe.chancedOutputs.chancedEntries)
            {
                repeat(parallel)
                {
                    if (GTValues.RNG.nextInt(10_000) <= entry.chance) reference += entry.ingredient.count
                }
            }
        }
        val referenceMean = reference.toDouble() / samples
        LOGGER.info("VERIFY trials distribution par={} mean={} reference={} delta={}% ({} ns/draw)",
                parallel, mean, referenceMean, (mean - referenceMean) / referenceMean * 100.0,
                (System.nanoTime() - started) / samples)

        val nested = append(map, multiply(map, recipe, 2), 7)
        LOGGER.info("VERIFY trials nested trials={}", nested.chancedOutputs.chancedEntries.map {
            ChancedOutputBatches.trialsOf(it)
        })

        for (huge in longArrayOf(16_384, 1_000_000, 200_000_000))
        {
            val built = multiply(map, recipe, huge.toInt())
            val startedAt = System.nanoTime()
            val iterations = 200
            var sample = 0
            repeat(iterations)
            {
                for (stack in built.getResultItemOutputs(3, 3, map)) sample = stack.count
            }
            LOGGER.info("VERIFY trials huge par={} entries={} maxView={} sample={} -> {} ns/draw",
                    huge, built.chancedOutputs.chancedEntries.size,
                    built.allItemOutputs.map { it.count }, sample,
                    (System.nanoTime() - startedAt) / iterations)
        }

        val plain = map.recipeList.firstOrNull { it.outputs.isNotEmpty() && it.fluidOutputs.isNotEmpty() }
        if (plain != null)
        {
            for (huge in longArrayOf(16_384, 200_000_000))
            {
                val built = multiply(map, plain, huge.toInt())
                LOGGER.info("VERIFY trials plain par={} outputs={} fluids={} maxView={}",
                        huge, built.outputs.map { it.count }, built.fluidOutputs.map { it.amount },
                        built.allItemOutputs.map { it.count })
            }
        }
    }

    private fun multiply(map: RecipeMap<*>, recipe: Recipe, operations: Int): Recipe = append(map, recipe, operations)

    private fun append(map: RecipeMap<*>, recipe: Recipe, operations: Int): Recipe
    {
        val builder = map.recipeBuilder()
        val append = builder.javaClass.methods.first { it.name == "append" && it.parameterCount == 3 }
        append.invoke(builder, recipe, operations, false)
        return builder.build().result
    }
}

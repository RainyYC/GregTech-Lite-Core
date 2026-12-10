package gregtechlite.gtlitecore.mixins.gregtech.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gregtech.integration.jei.multiblock.MultiblockInfoRecipeWrapper;
import gregtechlite.gtlitecore.mixins.hooks.Compat;
import mezz.jei.api.gui.IGuiItemStackGroup;
import mezz.jei.api.gui.ITooltipCallback;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Register the candidate slot tooltip callback only once per item stack group.
 * <p>
 * {@link MultiblockInfoRecipeWrapper#setItemStackGroup()} is called again on every structure
 * preview interaction (right-clicking a block to select it, or scrolling the page), and it
 * re-registers the tooltip callback every time. Vanilla JEI's
 * {@code IGuiItemStackGroup#addTooltipCallback} replaces the previous callback, so this is
 * harmless there. Had Enough Items, however, appends the callback to a list and invokes every
 * registered callback when rendering a tooltip, so every interaction used to append one more
 * copy of the pattern predicate tooltips (e.g. {@code 精确：1}) to the candidate slot tooltip.
 * <p>
 * A new {@link mezz.jei.gui.recipes.RecipeLayout} comes with a new item stack group, so the
 * callback is still re-registered when the layout changes; only redundant registrations on the
 * same group are dropped.
 *
 * @author Magic_Sweepy
 */
@Compat(modId = { "jei", "gregtech" })
@Mixin(value = MultiblockInfoRecipeWrapper.class, remap = false)
public abstract class MixinMultiblockInfoRecipeWrapper
{
    @Unique
    private IGuiItemStackGroup gtlitecore$tooltipCallbackGroup;

    @WrapOperation(method = "setItemStackGroup",
                   at = @At(value = "INVOKE",
                            target = "Lmezz/jei/api/gui/IGuiItemStackGroup;addTooltipCallback(Lmezz/jei/api/gui/ITooltipCallback;)V"))
    private void gtlitecore$addTooltipCallbackOnce(IGuiItemStackGroup itemStackGroup,
                                                   ITooltipCallback<ItemStack> tooltipCallback,
                                                   Operation<Void> original)
    {
        if (gtlitecore$tooltipCallbackGroup != itemStackGroup)
        {
            gtlitecore$tooltipCallbackGroup = itemStackGroup;
            original.call(itemStackGroup, tooltipCallback);
        }
    }
}

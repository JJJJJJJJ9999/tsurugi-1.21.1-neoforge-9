package net.tsurugi.suit;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Removes vanilla's armour caps.
 * 1. The armour (30) and toughness (20) attributes can no longer be clamped, so values above those are kept.
 * 2. Vanilla's damage formula never lets armour cut more than 80% (it clamps the armour term to 20/25). The
 *    formula is re-evaluated without that clamp, so armour above 20 keeps helping until damage reaches zero.
 */
public class ArmorCap {
    private static final double LIFTED = 1_000_000.0;
    private final Map<LivingEntity, Float> pending = new WeakHashMap<>();

    /** Raises the maximum of the armour and toughness attributes. Found by type and value, not by name. */
    public static void removeAttributeCaps() {
        lift((Object) Attributes.ARMOR.value(), 30.0);
        lift((Object) Attributes.ARMOR_TOUGHNESS.value(), 20.0);
    }

    private static void lift(Object attribute, double oldMax) {
        if (!(attribute instanceof RangedAttribute)) return;
        try {
            for (Field f : RangedAttribute.class.getDeclaredFields()) {
                if (f.getType() != double.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                if (f.getDouble(attribute) == oldMax) f.setDouble(attribute, LIFTED);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // leave the attribute as it is
        }
    }

    private static double vanilla(double d, double a, double t) {
        double g = Math.min(Math.max(a - d / (2.0 + t / 4.0), a * 0.2), 20.0);
        return d * (1.0 - g / 25.0);
    }

    private static double uncapped(double d, double a, double t) {
        double g = Math.max(a - d / (2.0 + t / 4.0), a * 0.2);
        return d * Math.max(0.0, 1.0 - g / 25.0);
    }

    private void record(LivingEntity e, float amount, DamageSource src) {
        if (src.is(DamageTypeTags.BYPASSES_ARMOR) || e.getArmorValue() <= 20) {
            pending.remove(e);
        } else {
            pending.put(e, amount);
        }
    }

    private float adjust(LivingEntity e, float afterVanilla) {
        Float before = pending.remove(e);
        if (before == null || before <= 0f) return afterVanilla;
        double a = e.getArmorValue();
        double t = e.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        double v = vanilla(before, a, t);
        if (v <= 0.0) return afterVanilla;
        return (float) (afterVanilla * (uncapped(before, a, t) / v));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onIncoming(LivingIncomingDamageEvent e) {
        record(e.getEntity(), e.getAmount(), e.getSource());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDamage(LivingDamageEvent.Pre e) {
        e.setNewDamage(adjust(e.getEntity(), e.getNewDamage()));
    }
}

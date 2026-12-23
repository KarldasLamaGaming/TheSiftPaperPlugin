package de.lamamc.sift.core.enchanter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rules of the Sculk Enchanter (phase 4, alpha.40, phase4.enchanter): it raises an enchantment by one level at a time,
 * up to its vanilla maximum + {@code maxBonus} (2); since alpha.42m from any level, not only from the maximum.
 * Single-level enchantments (Mending, Silk Touch …) and enchantments outside the whitelist cannot be raised; per
 * enchantment the bonus can be lower. {@code maxBoostedPerItem} limits how many enchantments of one item may be above
 * their maximum (0 = no limit).
 */
public final class EnchantBoost {

    /** Cost of one step. */
    public record Cost(int charoite, int levels) {
    }

    public record Settings(int maxBonus, int maxBoostedPerItem, Set<String> singleLevel, Set<String> whitelist,
                           Map<String, Integer> maxBonusPerEnchantment, Cost upToMax, List<Cost> costs) {

        /** Cost of the step from {@code level}: up to the maximum, or to maximum + 1, + 2 … ({@code costs}). */
        public Cost costFrom(int level, int vanillaMax) {
            return level < vanillaMax ? upToMax : costs.get(Math.min(level - vanillaMax, costs.size() - 1));
        }

        /** Bonus allowed for this enchantment (0 = cannot be raised). */
        public int bonusFor(String enchantment, int vanillaMax) {
            if (vanillaMax <= 1 || singleLevel.contains(enchantment) || !whitelist.isEmpty() && !whitelist.contains(enchantment)) {
                return 0;
            }
            return Math.max(0, Math.min(maxBonus, maxBonusPerEnchantment.getOrDefault(enchantment, maxBonus)));
        }
    }

    /** One possible step: raise {@code enchantment} from {@code from} to {@code to} for {@code cost}. */
    public record Option(String enchantment, int from, int to, Cost cost) {
    }

    public enum Refusal { AT_LIMIT, NOT_ALLOWED, TOO_MANY_BOOSTED }

    private EnchantBoost() {
    }

    /** Why an enchantment cannot be raised now, or null if it can. */
    public static Refusal check(Settings settings, Map<String, Integer> levels, Map<String, Integer> vanillaMax, String enchantment) {
        int max = vanillaMax.getOrDefault(enchantment, 1);
        int level = levels.getOrDefault(enchantment, 0);
        int bonus = settings.bonusFor(enchantment, max);
        if (bonus == 0) {
            return Refusal.NOT_ALLOWED;
        }
        if (level >= max + bonus) {
            return Refusal.AT_LIMIT;
        }
        if (level == max && settings.maxBoostedPerItem() > 0
                && boosted(levels, vanillaMax) >= settings.maxBoostedPerItem()) {
            return Refusal.TOO_MANY_BOOSTED;
        }
        return null;
    }

    /** The steps the menu offers for this item, in the item's order. */
    public static List<Option> options(Settings settings, Map<String, Integer> levels, Map<String, Integer> vanillaMax) {
        List<Option> options = new ArrayList<>();
        for (var entry : levels.entrySet()) {
            String enchantment = entry.getKey();
            if (check(settings, levels, vanillaMax, enchantment) == null) {
                Cost cost = settings.costFrom(entry.getValue(), vanillaMax.getOrDefault(enchantment, 1));
                options.add(new Option(enchantment, entry.getValue(), entry.getValue() + 1, cost));
            }
        }
        return options;
    }

    /** How many enchantments of the item are above their vanilla maximum. */
    public static int boosted(Map<String, Integer> levels, Map<String, Integer> vanillaMax) {
        return (int) levels.entrySet().stream().filter(e -> e.getValue() > vanillaMax.getOrDefault(e.getKey(), 1)).count();
    }

    /** The levels after applying one option. */
    public static Map<String, Integer> apply(Map<String, Integer> levels, Option option) {
        Map<String, Integer> result = new LinkedHashMap<>(levels);
        result.put(option.enchantment(), option.to());
        return result;
    }

    /** Whether the player can pay (levels in their XP bar, charoite in the menu). */
    public static boolean affordable(Cost cost, int playerLevels, int charoite, boolean creative) {
        return creative || playerLevels >= cost.levels() && charoite >= cost.charoite();
    }
}

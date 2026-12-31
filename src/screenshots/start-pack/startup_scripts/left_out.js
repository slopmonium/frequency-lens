// Recipe types of machines that are left out, as the pack's scripts still add recipes for them.
GTCEuStartupEvents.registry('gtceu:recipe_type', (event) => {
    ['pulverizer', 'primitive_ore_processing', 'steam_ore_processing', 'bulk_ore_processing_array', 'molten_destabilizing'].forEach(
        (type) => event.create(type).category('left_out').setMaxIOSize(3, 8, 3, 3)
    );
});

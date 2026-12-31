// Tags the pack's scripts expect. An empty one would stop them.
ServerEvents.tags('item', (event) => {
    event.add('gtceu:coal_dusts', 'gtceu:coal_dust');
    event.add('gtceu:coal_blocks', 'minecraft:coal_block');
});

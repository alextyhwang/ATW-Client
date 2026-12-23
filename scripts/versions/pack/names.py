"""What the pictures of 1.8.9 are called in later versions, and where the split ones sit in the old sheets.

Names only. A name that a version does not know is skipped by the converter, so one list serves them all.
"""

# items/<old> in 1.8.9 -> item/<new> since 1.13. Pictures not listed kept their name.
ITEMS = {
    "apple_golden": "golden_apple", "beef_cooked": "cooked_beef", "beef_raw": "beef", "boat": "oak_boat", "book_enchanted": "enchanted_book", "book_normal": "book",
    "book_writable": "writable_book", "book_written": "written_book", "bow_standby": "bow", "bucket_empty": "bucket", "bucket_lava": "lava_bucket",
    "bucket_milk": "milk_bucket", "bucket_water": "water_bucket", "carrot_golden": "golden_carrot", "chicken_cooked": "cooked_chicken", "chicken_raw": "chicken",
    "door_acacia": "acacia_door", "door_birch": "birch_door", "door_dark_oak": "dark_oak_door", "door_iron": "iron_door", "door_jungle": "jungle_door",
    "door_spruce": "spruce_door", "door_wood": "oak_door", "dye_powder_black": "ink_sac black_dye", "dye_powder_blue": "lapis_lazuli blue_dye",
    "dye_powder_brown": "cocoa_beans brown_dye", "dye_powder_cyan": "cyan_dye", "dye_powder_gray": "gray_dye", "dye_powder_green": "cactus_green green_dye",
    "dye_powder_light_blue": "light_blue_dye", "dye_powder_lime": "lime_dye", "dye_powder_magenta": "magenta_dye", "dye_powder_orange": "orange_dye",
    "dye_powder_pink": "pink_dye", "dye_powder_purple": "purple_dye", "dye_powder_red": "rose_red red_dye", "dye_powder_silver": "light_gray_dye",
    "dye_powder_white": "bone_meal white_dye", "dye_powder_yellow": "dandelion_yellow yellow_dye", "fireball": "fire_charge", "fireworks": "firework_rocket",
    "fireworks_charge": "firework_star", "fireworks_charge_overlay": "firework_star_overlay", "fish_clownfish_raw": "tropical_fish", "fish_cod_cooked": "cooked_cod",
    "fish_cod_raw": "cod", "fish_pufferfish_raw": "pufferfish", "fish_salmon_cooked": "cooked_salmon", "fish_salmon_raw": "salmon", "fishing_rod_uncast": "fishing_rod",
    "gold_axe": "golden_axe", "gold_boots": "golden_boots", "gold_chestplate": "golden_chestplate", "gold_helmet": "golden_helmet", "gold_hoe": "golden_hoe",
    "gold_horse_armor": "golden_horse_armor", "gold_leggings": "golden_leggings", "gold_pickaxe": "golden_pickaxe", "gold_shovel": "golden_shovel",
    "gold_sword": "golden_sword", "map_empty": "map", "map_filled": "filled_map", "melon": "melon_slice", "melon_speckled": "glistering_melon_slice",
    "minecart_chest": "chest_minecart", "minecart_command_block": "command_block_minecart", "minecart_furnace": "furnace_minecart", "minecart_hopper": "hopper_minecart",
    "minecart_normal": "minecart", "minecart_tnt": "tnt_minecart", "mutton_cooked": "cooked_mutton", "mutton_raw": "mutton", "netherbrick": "nether_brick",
    "porkchop_cooked": "cooked_porkchop", "porkchop_raw": "porkchop", "potato_baked": "baked_potato", "potato_poisonous": "poisonous_potato",
    "potion_bottle_drinkable": "potion", "potion_bottle_empty": "glass_bottle", "potion_bottle_splash": "splash_potion", "rabbit_cooked": "cooked_rabbit", "rabbit_raw": "rabbit",
    "redstone_dust": "redstone", "reeds": "sugar_cane", "seeds_melon": "melon_seeds", "seeds_pumpkin": "pumpkin_seeds", "seeds_wheat": "wheat_seeds", "sign": "sign oak_sign",
    "slimeball": "slime_ball", "spider_eye_fermented": "fermented_spider_eye", "wood_axe": "wooden_axe", "wood_hoe": "wooden_hoe", "wood_pickaxe": "wooden_pickaxe",
    "wood_shovel": "wooden_shovel", "wood_sword": "wooden_sword", "wooden_armorstand": "armor_stand", "empty_armor_slot_boots": "empty_armor_slot_boots",
    **{"record_" + n: "music_disc_" + n for n in ("11", "13", "blocks", "cat", "chirp", "far", "mall", "mellohi", "stal", "strad", "wait", "ward")},
}

# Other pictures that moved, old path -> new paths, below textures/. Each may exist in some versions only.
MOVED = {
    "misc/enchanted_item_glint": "misc/enchanted_glint_item misc/enchanted_glint_entity misc/enchanted_glint_armor",
    "environment/sun": "environment/celestial/sun",
    "entity/zombie_pigman": "entity/zombified_piglin", "entity/iron_golem": "entity/iron_golem/iron_golem", "entity/cow/mooshroom": "entity/cow/red_mooshroom entity/cow/mooshroom_red",
    "entity/cow/cow": "entity/cow/temperate_cow entity/cow/cow_temperate", "entity/pig/pig": "entity/pig/temperate_pig entity/pig/pig_temperate",
    "entity/chicken": "entity/chicken/temperate_chicken entity/chicken/chicken_temperate", "entity/squid": "entity/squid/squid", "entity/blaze": "entity/blaze/blaze",
    "entity/cat/black": "entity/cat/cat_black", "entity/cat/red": "entity/cat/cat_red", "entity/cat/siamese": "entity/cat/cat_siamese",
    "entity/banner_base": "entity/banner/banner_base", "entity/beacon_beam": "entity/beacon/beacon_beam", "entity/end_portal": "entity/end_portal/end_portal",
    "entity/enchanting_table_book": "entity/enchantment/enchanting_table_book", "entity/endermite": "entity/endermite/endermite", "entity/silverfish": "entity/silverfish/silverfish",
    "entity/experience_orb": "entity/experience/experience_orb", "entity/guardian_beam": "entity/guardian/guardian_beam", "entity/guardian_elder": "entity/guardian/guardian_elder",
    "entity/lead_knot": "entity/lead_knot/lead_knot", "entity/spider_eyes": "entity/spider/spider_eyes",
    "entity/endercrystal/endercrystal": "entity/end_crystal/end_crystal", "entity/endercrystal/endercrystal_beam": "entity/end_crystal/end_crystal_beam",
    **{f"models/armor/{m}_layer_{n}{o}": f"entity/equipment/humanoid{'_leggings' if n == 2 else ''}/{m}{o}"
       for m in ("chainmail", "diamond", "gold", "iron", "leather") for n in (1, 2) for o in (("", "_overlay") if m == "leather" else ("",))},
}

MOON = ("full_moon", "waning_gibbous", "third_quarter", "waning_crescent", "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous")

# particle/particles.png: 8 pixel cells, column and row.
PARTICLES = {
    **{f"generic_{i}": (i, 0) for i in range(8)}, "splash_0": (0, 1), "splash_1": (4, 1), "splash_2": (5, 1), "splash_3": (6, 1),
    "bubble": (0, 2), "flame": (0, 3), "lava": (1, 3), "note": (0, 4), "critical_hit": (1, 4), "enchanted_hit": (2, 4), "heart": (0, 5), "angry": (1, 5), "glint": (2, 5),
    "drip_hang": (0, 7), "drip_fall": (1, 7), "drip_land": (2, 7), **{f"effect_{i}": (i, 8) for i in range(8)},
    **{f"spell_{i}": (i, 9) for i in range(8)}, **{f"spark_{i}": (i, 10) for i in range(8)}, **{f"glitter_{i}": (i, 10) for i in range(8)},
    **{"sga_" + chr(97 + i): ((i + 1) % 16, 14 + (i + 1) // 16) for i in range(26)},
}

# painting/paintings_kristoffer_zetterstrand.png: 16 pixel cells, x, y, width, height.
PAINTINGS = {
    "kebab": (0, 0, 1, 1), "aztec": (1, 0, 1, 1), "alban": (2, 0, 1, 1), "aztec2": (3, 0, 1, 1), "bomb": (4, 0, 1, 1), "plant": (5, 0, 1, 1), "wasteland": (6, 0, 1, 1),
    "pool": (0, 2, 2, 1), "courbet": (2, 2, 2, 1), "sea": (4, 2, 2, 1), "sunset": (6, 2, 2, 1), "creebet": (8, 2, 2, 1), "wanderer": (0, 4, 1, 2), "graham": (1, 4, 1, 2),
    "match": (0, 8, 2, 2), "bust": (2, 8, 2, 2), "stage": (4, 8, 2, 2), "void": (6, 8, 2, 2), "skull_and_roses": (8, 8, 2, 2), "wither": (10, 8, 2, 2),
    "fighters": (0, 6, 4, 2), "pointer": (0, 12, 4, 4), "pigscene": (4, 12, 4, 4), "burning_skull": (8, 12, 4, 4), "skeleton": (12, 4, 4, 3), "donkey_kong": (12, 7, 4, 3),
    "back": (12, 0, 1, 1),
}

# container/inventory.png of 1.8.9: effect icons, 18 pixel cells below y = 198.
EFFECTS = {
    "speed": (0, 0), "slowness": (1, 0), "haste": (2, 0), "mining_fatigue": (3, 0), "strength": (4, 0), "weakness": (5, 0), "poison": (6, 0), "regeneration": (7, 0),
    "invisibility": (0, 1), "hunger": (1, 1), "jump_boost": (2, 1), "nausea": (3, 1), "night_vision": (4, 1), "blindness": (5, 1), "resistance": (6, 1),
    "fire_resistance": (7, 1), "water_breathing": (0, 2), "wither": (1, 2), "absorption": (2, 2),
}

# map/map_icons.png: 8 pixel cells.
MAP_ICONS = {"player": (0, 0), "frame": (1, 0), "red_marker": (2, 0), "blue_marker": (3, 0)}

# Split sprites (1.20.2) that look the same in 1.8.9: sheet there -> name, x, y, width, height.
CLASSIC = {
    "book": """
        widget/page_backward 0 205 23 13, widget/page_backward_highlighted 23 205 23 13, widget/page_forward 0 192 23 13,
        widget/page_forward_highlighted 23 192 23 13""",
    "container/anvil": """
        container/anvil/error 176 0 28 21, container/anvil/text_field 0 166 110 16, container/anvil/text_field_disabled 0 182 110 16,
        container/cartography_table/error 176 0 28 21, container/grindstone/error 176 0 28 21, container/smithing/error 176 0 28 21""",
    "container/beacon": """
        container/beacon/button 0 219 22 22, container/beacon/button_disabled 44 219 22 22, container/beacon/button_highlighted 66 219 22 22,
        container/beacon/button_selected 22 219 22 22, container/beacon/cancel 112 220 18 18, container/beacon/confirm 90 220 18 18""",
    "container/brewing_stand": """
        container/brewing_stand/brew_progress 176 0 9 28, container/brewing_stand/bubbles 185 0 12 29""",
    "container/creative_inventory/tabs": """
        container/creative_inventory/scroller 232 0 12 15, container/creative_inventory/scroller_disabled 244 0 12 15, container/loom/scroller 232 0 12 15,
        container/loom/scroller_disabled 244 0 12 15, container/stonecutter/scroller 232 0 12 15, container/stonecutter/scroller_disabled 244 0 12 15""",
    "container/enchanting_table": """
        container/enchanting_table/enchantment_slot 0 166 108 19, container/enchanting_table/enchantment_slot_disabled 0 185 108 19,
        container/enchanting_table/enchantment_slot_highlighted 0 204 108 19, container/enchanting_table/level_1 0 223 16 16,
        container/enchanting_table/level_1_disabled 0 239 16 16, container/enchanting_table/level_2 16 223 16 16,
        container/enchanting_table/level_2_disabled 16 239 16 16, container/enchanting_table/level_3 32 223 16 16,
        container/enchanting_table/level_3_disabled 32 239 16 16""",
    "container/furnace": """
        container/blast_furnace/burn_progress 176 14 24 16, container/blast_furnace/lit_progress 176 0 14 14, container/furnace/burn_progress 176 14 24 16,
        container/furnace/lit_progress 176 0 14 14, container/smoker/burn_progress 176 14 24 16, container/smoker/lit_progress 176 0 14 14""",
    "container/inventory": """
        container/inventory/effect_background_large 0 166 120 32""",
    "container/stats_icons": """
        statistics/block_mined 54 18 18 18, statistics/header 0 18 18 18, statistics/item_broken 72 18 18 18, statistics/item_crafted 18 18 18 18,
        statistics/item_used 36 18 18 18""",
    "container/villager": """
        container/villager/out_of_stock 211 0 28 21""",
    "icons": """
        boss_bar/pink_background 0 74 182 5, boss_bar/pink_progress 0 79 182 5, hud/air 16 18 9 9, hud/air_bursting 25 18 9 9, hud/armor_full 34 9 9 9,
        hud/crosshair 0 0 15 15, hud/experience_bar_background 0 64 182 5, hud/experience_bar_progress 0 69 182 5, hud/food_empty 16 27 9 9,
        hud/food_empty_hunger 133 27 9 9, hud/food_full 52 27 9 9, hud/food_full_hunger 88 27 9 9, hud/food_half 61 27 9 9, hud/food_half_hunger 97 27 9 9,
        hud/heart/absorbing_full 160 0 9 9, hud/heart/absorbing_full_blinking 160 0 9 9, hud/heart/absorbing_half 169 0 9 9,
        hud/heart/absorbing_half_blinking 169 0 9 9, hud/heart/absorbing_hardcore_full 160 45 9 9, hud/heart/absorbing_hardcore_full_blinking 160 45 9 9,
        hud/heart/absorbing_hardcore_half 169 45 9 9, hud/heart/absorbing_hardcore_half_blinking 169 45 9 9, hud/heart/container 16 0 9 9,
        hud/heart/container_blinking 25 0 9 9, hud/heart/container_hardcore 16 0 9 9, hud/heart/container_hardcore_blinking 25 0 9 9, hud/heart/full 52 0 9 9,
        hud/heart/full_blinking 70 0 9 9, hud/heart/half 61 0 9 9, hud/heart/half_blinking 79 0 9 9, hud/heart/hardcore_full 52 45 9 9,
        hud/heart/hardcore_full_blinking 70 45 9 9, hud/heart/hardcore_half 61 45 9 9, hud/heart/hardcore_half_blinking 79 45 9 9,
        hud/heart/poisoned_full 88 0 9 9, hud/heart/poisoned_full_blinking 106 0 9 9, hud/heart/poisoned_half 97 0 9 9,
        hud/heart/poisoned_half_blinking 115 0 9 9, hud/heart/poisoned_hardcore_full 88 45 9 9, hud/heart/poisoned_hardcore_full_blinking 106 45 9 9,
        hud/heart/poisoned_hardcore_half 97 45 9 9, hud/heart/poisoned_hardcore_half_blinking 115 45 9 9, hud/heart/vehicle_container 16 0 9 9,
        hud/heart/vehicle_full 88 9 9 9, hud/heart/vehicle_half 97 9 9 9, hud/heart/withered_full 124 0 9 9, hud/heart/withered_full_blinking 142 0 9 9,
        hud/heart/withered_half 133 0 9 9, hud/heart/withered_half_blinking 151 0 9 9, hud/heart/withered_hardcore_full 124 45 9 9,
        hud/heart/withered_hardcore_full_blinking 142 45 9 9, hud/heart/withered_hardcore_half 133 45 9 9,
        hud/heart/withered_hardcore_half_blinking 151 45 9 9, hud/jump_bar_background 0 84 182 5, hud/jump_bar_cooldown 0 74 182 5,
        hud/jump_bar_progress 0 89 182 5, icon/ping_1 0 47 10 8, icon/ping_2 0 39 10 8, icon/ping_3 0 31 10 8, icon/ping_4 0 23 10 8, icon/ping_5 0 15 10 8,
        icon/ping_unknown 0 55 10 8, server_list/incompatible 0 55 10 8, server_list/ping_1 0 47 10 8, server_list/ping_2 0 39 10 8,
        server_list/ping_3 0 31 10 8, server_list/ping_4 0 23 10 8, server_list/ping_5 0 15 10 8, server_list/pinging_1 10 176 10 8,
        server_list/pinging_2 10 184 10 8, server_list/pinging_3 10 192 10 8, server_list/pinging_4 10 200 10 8, server_list/pinging_5 10 208 10 8,
        server_list/unreachable 0 55 10 8""",
    "resource_packs": """
        server_list/move_down 79 0 32 32, server_list/move_down_highlighted 79 32 32 32, server_list/move_up 111 0 32 32,
        server_list/move_up_highlighted 111 32 32 32, statistics/sort_down 78 14 18 18, statistics/sort_up 110 0 18 18, transferable_list/move_down 64 0 32 32,
        transferable_list/move_down_highlighted 64 32 32 32, transferable_list/move_up 96 0 32 32, transferable_list/move_up_highlighted 96 32 32 32,
        transferable_list/select 0 0 32 32, transferable_list/select_highlighted 0 32 32 32, transferable_list/unselect 32 0 32 32,
        transferable_list/unselect_highlighted 32 32 32 32, world_list/join 0 0 32 32, world_list/join_highlighted 0 32 32 32""",
    "server_selection": """
        server_list/join 0 0 32 32, server_list/join_highlighted 0 32 32 32, world_list/marked_join 0 0 32 32, world_list/marked_join_highlighted 0 32 32 32""",
    "spectator_widgets": """
        spectator/close 128 0 16 16, spectator/scroll_left 144 0 16 16, spectator/scroll_right 160 0 16 16, spectator/teleport_to_player 0 0 16 16,
        spectator/teleport_to_team 16 0 16 16""",
    "widgets": """
        hud/hotbar 0 0 182 22, hud/hotbar_selection 0 22 24 23, icon/draft_report 182 24 15 15, notification/1 198 22 8 8, notification/2 206 22 8 8,
        notification/3 214 22 8 8, notification/4 222 22 8 8, notification/5 230 22 8 8, widget/button 0 66 200 20, widget/button_disabled 0 46 200 20,
        widget/locked_button 0 146 20 20, widget/locked_button_disabled 0 186 20 20, widget/slider 0 46 200 20, widget/unlocked_button 20 146 20 20,
        widget/unlocked_button_disabled 20 186 20 20""",
}

# Where the same sprites sit in the sheets of 1.16 to 1.20.1; one picture may stand in several places.
SHEETS = {
    "advancements/tabs": """
        advancements/tab_above_left 0 0 28 32, advancements/tab_above_left_selected 0 32 28 32, advancements/tab_left_top 0 64 32 28,
        advancements/tab_left_top_selected 0 92 32 28, advancements/tab_above_middle 28 0 28 32, advancements/tab_above_middle_selected 28 32 28 32,
        advancements/tab_left_top 32 64 32 28, advancements/tab_left_middle_selected 32 92 32 28, advancements/tab_above_right 56 0 28 32,
        advancements/tab_above_right_selected 56 32 28 32, advancements/tab_left_top 64 64 32 28, advancements/tab_left_bottom_selected 64 92 32 28,
        advancements/tab_below_left 84 0 28 32, advancements/tab_below_left_selected 84 32 28 32, advancements/tab_right_top 96 64 32 28,
        advancements/tab_right_top_selected 96 92 32 28, advancements/tab_below_middle 112 0 28 32, advancements/tab_below_middle_selected 112 32 28 32,
        advancements/tab_right_top 128 64 32 28, advancements/tab_right_middle_selected 128 92 32 28, advancements/tab_below_right 140 0 28 32,
        advancements/tab_below_right_selected 140 32 28 32, advancements/tab_right_top 160 64 32 28, advancements/tab_right_bottom_selected 160 92 32 28""",
    "advancements/widgets": """
        advancements/box_obtained 0 0 200 26, advancements/box_unobtained 0 26 200 26, advancements/title_box 0 52 200 26,
        advancements/task_frame_obtained 0 128 26 26, advancements/task_frame_unobtained 0 154 26 26, advancements/challenge_frame_obtained 26 128 26 26,
        advancements/challenge_frame_unobtained 26 154 26 26, advancements/goal_frame_obtained 52 128 26 26, advancements/goal_frame_unobtained 52 154 26 26""",
    "bars": """
        boss_bar/pink_background 0 0 182 5, boss_bar/pink_progress 0 5 182 5, boss_bar/blue_background 0 10 182 5, boss_bar/blue_progress 0 15 182 5,
        boss_bar/red_background 0 20 182 5, boss_bar/red_progress 0 25 182 5, boss_bar/green_background 0 30 182 5, boss_bar/green_progress 0 35 182 5,
        boss_bar/yellow_background 0 40 182 5, boss_bar/yellow_progress 0 45 182 5, boss_bar/purple_background 0 50 182 5, boss_bar/purple_progress 0 55 182 5,
        boss_bar/white_background 0 60 182 5, boss_bar/white_progress 0 65 182 5, boss_bar/notched_6_progress 0 80 182 5,
        boss_bar/notched_6_progress 0 85 182 5, boss_bar/notched_10_progress 0 90 182 5, boss_bar/notched_10_progress 0 95 182 5,
        boss_bar/notched_12_progress 0 100 182 5, boss_bar/notched_12_progress 0 105 182 5, boss_bar/notched_20_progress 0 110 182 5,
        boss_bar/notched_20_progress 0 115 182 5""",
    "book": """
        widget/page_forward 0 192 23 13, widget/page_backward 0 205 23 13, widget/page_forward_highlighted 23 192 23 13,
        widget/page_backward_highlighted 23 205 23 13""",
    "chat_tags": """
        icon/chat_modified 0 0 9 9""",
    "checkbox": """
        widget/checkbox 0 0 20 20, widget/checkbox_selected 0 20 20 20, widget/checkbox_highlighted 20 0 20 20,
        widget/checkbox_selected_highlighted 20 20 20 20""",
    "checkmark": """
        icon/checkmark 0 0 9 8""",
    "container/anvil": """
        container/anvil/text_field 0 166 110 16, container/anvil/text_field_disabled 0 182 110 16, container/anvil/error 176 0 28 21""",
    "container/beacon": """
        container/beacon/button 0 219 22 22, container/beacon/button_selected 22 219 22 22, container/beacon/button_disabled 44 219 22 22,
        container/beacon/button_highlighted 66 219 22 22, container/beacon/confirm 90 220 18 18, container/beacon/cancel 112 220 18 18""",
    "container/blast_furnace": """
        container/blast_furnace/lit_progress 176 0 14 14, container/blast_furnace/burn_progress 176 14 24 16""",
    "container/brewing_stand": """
        container/brewing_stand/brew_progress 176 0 9 28, container/brewing_stand/fuel_length 176 29 18 4, container/brewing_stand/bubbles 185 0 12 29""",
    "container/cartography_table": """
        container/cartography_table/locked 52 214 10 14, container/cartography_table/map 176 0 66 66, container/cartography_table/scaled_map 176 66 66 66,
        container/cartography_table/duplicated_map 176 132 50 66, container/cartography_table/error 226 132 28 21""",
    "container/creative_inventory/tabs": """
        container/creative_inventory/tab_top_unselected_6 0 0 26 32, container/creative_inventory/tab_top_selected_1 0 32 26 32,
        container/creative_inventory/tab_bottom_unselected_2 0 64 26 32, container/creative_inventory/tab_bottom_selected_1 0 96 26 32,
        container/creative_inventory/tab_top_unselected_6 26 0 26 32, container/creative_inventory/tab_top_selected_2 26 32 26 32,
        container/creative_inventory/tab_bottom_unselected_2 26 64 26 32, container/creative_inventory/tab_bottom_selected_3 26 96 26 32,
        container/creative_inventory/tab_top_unselected_6 52 0 26 32, container/creative_inventory/tab_top_selected_2 52 32 26 32,
        container/creative_inventory/tab_bottom_unselected_2 52 64 26 32, container/creative_inventory/tab_bottom_selected_3 52 96 26 32,
        container/creative_inventory/tab_top_unselected_6 78 0 26 32, container/creative_inventory/tab_top_selected_2 78 32 26 32,
        container/creative_inventory/tab_bottom_unselected_2 78 64 26 32, container/creative_inventory/tab_bottom_selected_3 78 96 26 32,
        container/creative_inventory/tab_top_unselected_6 104 0 26 32, container/creative_inventory/tab_top_selected_2 104 32 26 32,
        container/creative_inventory/tab_bottom_unselected_2 104 64 26 32, container/creative_inventory/tab_bottom_selected_3 104 96 26 32,
        container/creative_inventory/tab_top_unselected_6 130 0 26 32, container/creative_inventory/tab_top_selected_2 130 32 26 32,
        container/creative_inventory/tab_bottom_unselected_2 130 64 26 32, container/creative_inventory/tab_bottom_selected_3 130 96 26 32,
        container/creative_inventory/tab_top_unselected_6 156 0 26 32, container/creative_inventory/tab_top_selected_7 156 32 26 32,
        container/creative_inventory/tab_bottom_unselected_2 156 64 26 32, container/creative_inventory/tab_bottom_selected_7 156 96 26 32,
        container/loom/scroller 232 0 12 15, container/loom/scroller_disabled 244 0 12 15""",
    "container/enchanting_table": """
        container/enchanting_table/enchantment_slot 0 166 108 19, container/enchanting_table/enchantment_slot_disabled 0 185 108 19,
        container/enchanting_table/enchantment_slot_highlighted 0 204 108 19, container/enchanting_table/level_1 0 223 16 16,
        container/enchanting_table/level_1_disabled 0 239 16 16, container/enchanting_table/level_2 16 223 16 16,
        container/enchanting_table/level_2_disabled 16 239 16 16, container/enchanting_table/level_3 32 223 16 16,
        container/enchanting_table/level_3_disabled 32 239 16 16""",
    "container/furnace": """
        container/furnace/lit_progress 176 0 14 14, container/furnace/burn_progress 176 14 24 16""",
    "container/gamemode_switcher": """
        gamemode_switcher/slot 0 75 26 26, gamemode_switcher/selection 26 75 26 26""",
    "container/grindstone": """
        container/grindstone/error 176 0 28 21""",
    "container/horse": """
        container/horse/chest_slots 0 166 90 54, container/horse/armor_slot 0 220 18 18, container/horse/saddle_slot 18 220 18 18,
        container/horse/llama_armor_slot 36 220 18 18""",
    "container/inventory": """
        container/inventory/effect_background_large 0 166 120 32, container/inventory/effect_background_small 0 198 32 32, hud/effect_background 141 166 24 24,
        hud/effect_background_ambient 165 166 24 24""",
    "container/legacy_smithing": """
        container/anvil/error 176 0 28 21""",
    "container/loom": """
        container/loom/pattern 0 166 14 14, container/loom/pattern_selected 0 180 14 14, container/loom/pattern_highlighted 0 194 14 14,
        container/loom/banner_slot 176 0 16 16, container/loom/dye_slot 192 0 16 16, container/loom/pattern_slot 208 0 16 16,
        container/loom/scroller 232 0 12 15, container/loom/scroller_disabled 244 0 12 15""",
    "container/smithing": """
        container/smithing/error 176 0 28 21""",
    "container/smoker": """
        container/smoker/lit_progress 176 0 14 14, container/smoker/burn_progress 176 14 24 16""",
    "container/stats_icons": """
        statistics/header 0 18 18 18, statistics/sort_down 18 0 18 18, statistics/item_crafted 18 18 18 18, statistics/sort_up 36 0 18 18,
        statistics/item_used 36 18 18 18, statistics/block_mined 54 18 18 18, statistics/item_broken 72 18 18 18, statistics/item_picked_up 90 18 18 18,
        statistics/item_dropped 108 18 18 18""",
    "container/stonecutter": """
        container/stonecutter/recipe 0 166 16 18, container/stonecutter/recipe_selected 0 184 16 18, container/stonecutter/recipe_highlighted 0 202 16 18,
        container/stonecutter/scroller 176 0 12 15, container/stonecutter/scroller_disabled 188 0 12 15""",
    "container/villager2": """
        container/villager/discount_strikethrough 0 176 9 2, container/villager/experience_bar_background 0 186 102 5,
        container/villager/experience_bar_current 0 191 102 5, container/villager/scroller 0 199 6 27, container/villager/scroller_disabled 6 199 6 27,
        container/villager/trade_arrow 15 171 10 9, container/villager/trade_arrow_out_of_stock 25 171 10 9, container/villager/out_of_stock 311 0 28 21,
        container/anvil/error 312 0 28 21""",
    "icons": """
        hud/crosshair 0 0 15 15, icon/ping_5 0 15 10 8, icon/ping_4 0 23 10 8, icon/ping_3 0 31 10 8, icon/ping_2 0 39 10 8, icon/ping_1 0 47 10 8,
        icon/ping_unknown 0 55 10 8, hud/experience_bar_background 0 64 182 5, hud/experience_bar_progress 0 69 182 5, hud/jump_bar_cooldown 0 74 182 5,
        boss_bar/pink_progress 0 79 182 5, hud/jump_bar_background 0 84 182 5, hud/jump_bar_progress 0 89 182 5,
        hud/hotbar_attack_indicator_background 0 94 18 18, icon/ping_5 0 176 10 8, icon/ping_4 0 184 10 8, icon/ping_3 0 192 10 8, icon/ping_2 0 200 10 8,
        icon/ping_1 0 208 10 8, icon/ping_unknown 0 216 10 8, server_list/pinging_1 10 176 10 8, server_list/pinging_2 10 184 10 8,
        server_list/pinging_3 10 192 10 8, server_list/pinging_4 10 200 10 8, server_list/pinging_5 10 208 10 8, hud/heart/container 16 0 9 9,
        hud/armor_empty 16 9 9 9, hud/air 16 18 9 9, hud/food_empty 16 27 9 9, hud/heart/container 16 45 9 9, hud/hotbar_attack_indicator_progress 18 94 18 18,
        hud/heart/container_blinking 25 0 9 9, hud/armor_half 25 9 9 9, hud/air_bursting 25 18 9 9, hud/heart/container_blinking 25 45 9 9,
        hud/armor_full 34 9 9 9, hud/crosshair_attack_indicator_background 36 94 16 4, hud/heart/container_blinking 43 0 9 9, hud/armor_full 43 9 9 9,
        hud/heart/container_blinking 43 45 9 9, hud/heart/full 52 0 9 9, hud/heart/container 52 9 9 9, hud/food_full 52 27 9 9,
        hud/heart/hardcore_full 52 45 9 9, hud/crosshair_attack_indicator_progress 52 94 16 4, hud/heart/half 61 0 9 9, hud/heart/container_blinking 61 9 9 9,
        hud/food_half 61 27 9 9, hud/heart/hardcore_half 61 45 9 9, hud/crosshair_attack_indicator_full 68 94 16 16, hud/heart/full_blinking 70 0 9 9,
        hud/heart/hardcore_full_blinking 70 45 9 9, hud/heart/half_blinking 79 0 9 9, hud/heart/container_blinking 79 9 9 9,
        hud/heart/hardcore_half_blinking 79 45 9 9, hud/heart/poisoned_full 88 0 9 9, hud/heart/vehicle_full 88 9 9 9, hud/food_full_hunger 88 27 9 9,
        hud/heart/poisoned_hardcore_full 88 45 9 9, hud/heart/poisoned_half 97 0 9 9, hud/heart/vehicle_half 97 9 9 9, hud/food_half_hunger 97 27 9 9,
        hud/heart/poisoned_hardcore_half 97 45 9 9, hud/heart/poisoned_full_blinking 106 0 9 9, hud/heart/poisoned_hardcore_full_blinking 106 45 9 9,
        hud/heart/poisoned_half_blinking 115 0 9 9, hud/heart/poisoned_hardcore_half_blinking 115 45 9 9, hud/heart/withered_full 124 0 9 9,
        hud/heart/withered_hardcore_full 124 45 9 9, hud/heart/withered_half 133 0 9 9, hud/food_empty_hunger 133 27 9 9,
        hud/heart/withered_hardcore_half 133 45 9 9, hud/heart/withered_full_blinking 142 0 9 9, hud/heart/withered_hardcore_full_blinking 142 45 9 9,
        hud/heart/withered_half_blinking 151 0 9 9, hud/heart/withered_hardcore_half_blinking 151 45 9 9, hud/heart/absorbing_full 160 0 9 9,
        hud/heart/absorbing_hardcore_full 160 45 9 9, hud/heart/absorbing_half 169 0 9 9, hud/heart/absorbing_hardcore_half 169 45 9 9,
        hud/heart/frozen_full 178 0 9 9, hud/heart/frozen_hardcore_full 178 45 9 9, hud/heart/frozen_half 187 0 9 9, hud/heart/frozen_hardcore_half 187 45 9 9""",
    "info_icon": """
        icon/info 0 0 20 20""",
    "recipe_book": """
        recipe_book/page_forward 1 208 12 17, recipe_book/page_forward_highlighted 1 226 12 17, recipe_book/page_backward 14 208 12 17,
        recipe_book/page_backward_highlighted 14 226 12 17, recipe_book/slot_craftable 29 206 25 25, recipe_book/slot_many_craftable 29 231 25 25,
        recipe_book/slot_uncraftable 54 206 25 25, recipe_book/slot_uncraftable 54 231 25 25, recipe_book/overlay_recipe 82 208 32 32,
        recipe_book/filter_disabled 152 41 26 16, recipe_book/filter_disabled_highlighted 152 59 26 16, recipe_book/crafting_overlay 152 78 24 24,
        recipe_book/crafting_overlay_highlighted 152 104 24 24, recipe_book/furnace_overlay 152 130 24 24,
        recipe_book/furnace_overlay_highlighted 152 156 24 24, recipe_book/furnace_filter_disabled 152 182 26 16,
        recipe_book/furnace_filter_disabled_highlighted 152 200 26 16, recipe_book/tab 153 2 35 27, recipe_book/crafting_overlay_disabled 178 78 24 24,
        recipe_book/crafting_overlay_disabled_highlighted 178 104 24 24, recipe_book/furnace_overlay_disabled 178 130 24 24,
        recipe_book/furnace_overlay_disabled_highlighted 178 156 24 24, recipe_book/filter_enabled 180 41 26 16,
        recipe_book/filter_enabled_highlighted 180 59 26 16, recipe_book/furnace_filter_enabled 180 182 26 16,
        recipe_book/furnace_filter_enabled_highlighted 180 200 26 16, recipe_book/tab_selected 188 2 35 27""",
    "recipe_button": """
        recipe_book/button 0 0 20 18, recipe_book/button_highlighted 0 19 20 18""",
    "report_button": """
        social_interactions/report_button 0 0 20 20, social_interactions/report_button_highlighted 0 20 20 20,
        social_interactions/report_button_disabled 0 40 20 20""",
    "resource_packs": """
        world_list/join 0 0 32 32, world_list/join_highlighted 0 32 32 32, transferable_list/unselect 32 0 32 32,
        transferable_list/unselect_highlighted 32 32 32 32, transferable_list/move_down 64 0 32 32, transferable_list/move_down_highlighted 64 32 32 32,
        statistics/sort_down 78 14 18 18, server_list/move_down 79 0 32 32, server_list/move_down_highlighted 79 32 32 32,
        transferable_list/move_up 96 0 32 32, transferable_list/move_up_highlighted 96 32 32 32, statistics/sort_up 110 0 18 18,
        server_list/move_up 111 0 32 32, server_list/move_up_highlighted 111 32 32 32""",
    "server_selection": """
        server_list/join 0 0 32 32, server_list/join_highlighted 0 32 32 32, transferable_list/unselect 32 0 32 32,
        transferable_list/unselect_highlighted 32 32 32 32, transferable_list/move_down 49 0 32 32, transferable_list/move_down_highlighted 49 32 32 32,
        statistics/sort_down 63 14 18 18, server_list/move_down 64 0 32 32, server_list/move_down_highlighted 64 32 32 32,
        transferable_list/move_up 81 0 32 32, transferable_list/move_up_highlighted 81 32 32 32, statistics/sort_up 95 0 18 18, server_list/move_up 96 0 32 32,
        server_list/move_up_highlighted 96 32 32 32""",
    "slider": """
        widget/slider 0 0 200 20, widget/slider_highlighted 0 20 200 20, widget/button 0 40 200 20, widget/button_highlighted 0 60 200 20""",
    "social_interactions": """
        social_interactions/mute_button 0 38 20 20, social_interactions/mute_button_highlighted 0 58 20 20, social_interactions/background 1 1 236 34,
        social_interactions/unmute_button 20 38 20 20, social_interactions/unmute_button_highlighted 20 58 20 20, icon/search 243 1 12 12""",
    "spectator_widgets": """
        spectator/teleport_to_player 0 0 16 16, spectator/teleport_to_team 16 0 16 16, spectator/close 128 0 16 16, spectator/scroll_left 144 0 16 16,
        spectator/scroll_right 160 0 16 16""",
    "tab_button": """
        widget/tab_selected 0 0 130 24, widget/tab_selected_highlighted 0 24 130 24, widget/tab 0 48 130 24, widget/tab_highlighted 0 72 130 24""",
    "toasts": """
        toast/advancement 0 0 160 32, toast/recipe 0 32 160 32, toast/system 0 64 160 32, toast/tutorial 0 96 160 32, toast/movement_keys 176 0 20 20,
        toast/recipe_book 176 20 20 20, toast/mouse 196 0 20 20, toast/wooden_planks 196 20 20 20, toast/tree 216 0 20 20,
        toast/social_interactions 216 20 20 20, toast/right_click 236 20 20 20""",
    "unseen_notification": """
        icon/unseen_notification 0 0 10 10""",
    "widgets": """
        hud/hotbar 0 0 182 22, hud/hotbar_selection 0 22 24 23, widget/slider 0 46 200 20, widget/button 0 66 200 20, widget/button_highlighted 0 86 200 20,
        widget/locked_button 0 146 20 20, widget/locked_button_highlighted 0 166 20 20, widget/locked_button_disabled 0 186 20 20,
        widget/unlocked_button 20 146 20 20, widget/unlocked_button_highlighted 20 166 20 20, widget/unlocked_button_disabled 20 186 20 20,
        hud/hotbar_offhand_left 24 22 29 24, hud/hotbar_offhand_right 53 22 29 24, icon/draft_report 182 24 15 15, notification/1 198 22 8 8,
        notification/2 206 22 8 8, notification/3 214 22 8 8, notification/4 222 22 8 8, notification/5 230 22 8 8, hud/crosshair 240 0 15 15""",
    "world_selection": """
        world_list/join 0 0 32 32, world_list/join_highlighted 0 32 32 32, server_list/join 32 0 32 32, server_list/join_highlighted 32 32 32 32,
        world_list/join 38 0 32 32, world_list/join_highlighted 38 32 32 32, world_list/error 64 0 32 32, world_list/warning_highlighted 64 32 32 32,
        world_list/error 96 0 32 32, world_list/error_highlighted 96 32 32 32""",
}

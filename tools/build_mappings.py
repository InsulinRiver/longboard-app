"""Write the first-draft mapping tables. EVERY row is status=needs_review until the user approves it.
item_map.csv:     receipt item name -> nutrition key (or UNKNOWN / MEAL), plus role (main/side/drink/sauce)
modifier_map.csv: receipt modifier text -> class known / negligible / unknown_could_matter"""
import csv, os
D = os.path.join(os.path.dirname(__file__), "..", "data", "mappings")
ITEMS = [  # chain, receipt name, nutrition key, role, note
 ("mcdonalds","McDouble®","mcd.mcdouble","main",""),
 ("mcdonalds","10 pc. Chicken McNuggets®","mcd.nuggets10","main","sauce packets counted separately"),
 ("mcdonalds","20 pc. Chicken McNuggets®","mcd.nuggets20","main",""),
 ("mcdonalds","20 pc. Spicy Chicken McNuggets®","mcd.spicy_nuggets20","main",""),
 ("mcdonalds","Small French Fries","mcd.fries_small","side",""),
 ("mcdonalds","Medium French Fries","mcd.fries_medium","side",""),
 ("mcdonalds","Large French Fries","mcd.fries_large","side",""),
 ("mcdonalds","Large Diet Coke®","mcd.diet_coke_large","drink",""),
 ("mcdonalds","Quarter Pounder® with Cheese","mcd.qpc","main",""),
 ("wendys","Lg drink","FLAVOR_CHOICE","drink","size only; carbs come from the flavor picked on the next line (e.g. 'diet coke' -> Large Diet Coke)"),
 ("chick_fil_a","Spicy Chicken Sandwich","cfa.spicy_chicken_sandwich","main",""),
 ("chick_fil_a","Spicy Chicken Sandwich Meal","MEAL","main","container; its printed components are counted instead"),
 ("chick_fil_a","Medium Mac & Cheese","cfa.mac_medium","side",""),
 ("chick_fil_a","Small Mac & Cheese","cfa.mac_small","side",""),
 ("chick_fil_a","Chicken & Waffles Sandwich w/ Spicy Filet","cfa.chicken_waffles_spicy","main",""),
 ("chick_fil_a","Medium Diet Coke®","UNKNOWN","drink","official page lists only Frosted Diet Coke, not a fountain Diet Coke; engine's zero-sugar drink rule applies"),
 ("burger_king","Bacon Double Cheeseburger","bk.bacon_double_cheeseburger","main","source PDF is Nov 2022"),
 ("burger_king","20 Pc. Chicken Nuggets","bk.nuggets20","main","source PDF is Nov 2022"),
 ("burger_king","Small French Fries","bk.fries_small","side","source PDF is Nov 2022"),
 ("burger_king","Large French Fries","bk.fries_large","side","source PDF is Nov 2022"),
 ("sonic","RT 44® Diet Cherry Limeade","sonic.diet_cherry_limeade_rt44","drink",""),
 ("sonic","RT 44® Diet Coke®","sonic.diet_coke_rt44","drink",""),
 ("sonic","All-American Triple SONIC Smasher™","sonic.aa_smasher_triple","main",""),
 ("starbucks","Grande Iced Caffè Latte","sbux.iced_latte_grande","drink","official default recipe; receipt shows no milk change"),
]
NEG = "removing a topping/condiment can only lower carbs slightly; no official per-topping value snapshotted"
MODS = [  # chain, modifier text, class, nutrition key (known) or bound key (unknown), note
 *[("mcdonalds", t, "negligible", "", NEG) for t in ["NO Mustard","NO Ketchup","NO Diced Onions","NO Slivered Onions","NO Pickle"]],
 ("mcdonalds","ADD Plain","negligible","","printed alongside the NO lines; read as 'make it plain'"),
 ("mcdonalds","Tangy BBQ Dipping Sauce","known","mcd.tangy_bbq","one line per packet"),
 *[("wendys", t, "negligible", "", NEG) for t in ["No mayo","No shredded lettuce","No tomato","No pickle"]],
 *[("chick_fil_a", t, "negligible", "", NEG) for t in ["No Pickles","Remove Pickles"]],
 ("chick_fil_a","Classic Syrup","unknown_could_matter","cfa.classic_syrup","official syrup = 16 g, but the page doesn't say if the sandwich value already includes it"),
 *[("burger_king", t, "negligible", "", NEG) for t in ["No Pickle","No Ketchup","No Mustard"]],
 ("burger_king","Regular BBQ Dipping Sauce","known","bk.bbq_sauce","1 oz cup"),
 ("burger_king","Regular Honey Mustard Dipping Sauce","known","bk.honey_mustard_sauce","1 oz cup"),
 ("burger_king","Regular Zesty Dipping Sauce","known","bk.zesty_sauce","1 oz cup"),
 ("burger_king","Regular Hidden Valley Ranch Dip Cup","unknown_could_matter","","PDF lists 'Ranch Dipping Sauce', not this product name"),
 *[("sonic", t, "negligible", "", NEG) for t in ["Remove Diced Onions","Remove Lettuce","Remove Pickles","Remove Tomato","Remove Ketchup","Remove Mayo"]],
 ("sonic","Add Regular Bacon","known","sonic.bacon_addon",""),
 ("sonic","Add Easy Ice","negligible","","less ice"),
 ("sonic","Add Regular Lime Fruit","unknown_could_matter","","not in the official brochure; on a diet/zero-sugar drink the engine's zero_sugar_drink_addon rule counts it as 0 g"),
 ("sonic","Add Extra Diet Cherry Flavor","unknown_could_matter","sonic.cherry_addin_rt44_upper_bound","brochure has Cherry Add-In and Cherry Zero Sugar Add-In; which one this is isn't stated. On a diet/zero-sugar drink the engine's zero_sugar_drink_addon rule counts it as 0 g (receipt says 'Diet')"),
 ("sonic","Add Extra Lime Flavor","known","sonic.lime_addin_rt44","read as the brochure's 'LIME ADD-IN' at RT 44 size (the only drink it appears on is RT 44); 'Extra' read as one add-in portion. Brochure does not call it zero sugar, so it is counted at its official value"),
]
with open(os.path.join(D, "item_map.csv"), "w", newline="") as f:
    w = csv.writer(f); w.writerow(["chain","receipt_name","nutrition_key","role","status","note"])
    for c, n, k, r, note in ITEMS: w.writerow([c, n, k, r, "needs_review", note])
with open(os.path.join(D, "modifier_map.csv"), "w", newline="") as f:
    w = csv.writer(f); w.writerow(["chain","modifier","class","nutrition_key","status","note"])
    for c, n, k, key, note in MODS: w.writerow([c, n, k, key, "needs_review", note])
print(len(ITEMS), "items,", len(MODS), "modifiers")

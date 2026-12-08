# Official nutrition catalog

Values may be out of date; check the restaurant's current nutrition info.

Each chain object in `android/app/src/main/assets/nutrition/official/catalog.json` has an `as_of` date. That date is the day the shipped numbers were retrieved. A null `as_of` means this catalog ships no numbers for that chain.

Raw source files (chain HTML, PDFs, and API JSON) are not distributed. `catalog/official/raw/` is gitignored.

Item rows keep the item name, size, and nutrition numbers, plus the public `source_url` those numbers were read from. Menu marketing descriptions are not included.

## Wendy's US rows removed

The previous US rows came from a private ordering API, not a public nutrition page. The public page https://www.wendys.com/nutrition (retrieved 2026-12-07) publishes a United Kingdom nutrition PDF and no US carbohydrate table. Those US values were not matched exactly, so the rows were removed. Nothing was estimated.

| item_id | official_name | carbs_g |
|---|---|---|
| 248 | 10 PC. Chicken Nuggets | 22.0 |
| 382 | 10 PC. Spicy Chicken Nuggets | 22.0 |
| 3797 | 3 PC. Tenders | 22.0 |
| 35 | 4 PC. Chicken Nuggets | 9.0 |
| 452 | 4 PC. Spicy Chicken Nuggets | 9.0 |
| 3798 | 4 PC. Tenders | 29.0 |
| 33 | 6 PC. Chicken Nuggets | 13.0 |
| 381 | 6 PC. Spicy Chicken Nuggets | 13.0 |
| 420 | All-Natural Lemonade | 48.0 |
| 2555 | Apple Bites | 8.0 |
| 2927 | Apple Pecan Salad | 43.0 |
| 3708 | Asiago Ranch Club Sandwich, Classic | 55.0 |
| 3727 | Asiago Ranch Club Sandwich, Spicy | 56.0 |
| 27 | Bacon Cheese Baked Potato | 64.0 |
| 3713 | Bacon Double Stack™ | 25.0 |
| 2061 | Bacon, Egg & Cheese Biscuit | 34.0 |
| 2762 | Bacon, Egg & Swiss Croissant  | 34.0 |
| 2143 | Baconator Fries | 42.0 |
| 3838 | Baconator® | 36.0 |
| 331 | Barq's® Root Beer | 48.0 |
| 3833 | Big Bacon Classic® | 36.0 |
| 3841 | Big Bacon Classic® Double | 36.0 |
| 3842 | Big Bacon Classic® Triple | 36.0 |
| 3711 | Breakfast Baconator® | 36.0 |
| 3596 | Brownie Batter Chocolate Frosty Swirl™ | 59.0 |
| 3593 | Brownie Batter Vanilla Frosty Swirl™ | 60.0 |
| 3584 | Caramel Chocolate Frosty Swirl™ | 63.0 |
| 3662 | Caramel Cold Brew with Cream | 18.0 |
| 3616 | Caramel Crunch Chocolate Frosty Fusion™ | 73.0 |
| 3615 | Caramel Crunch Vanilla Frosty Fusion™ | 73.0 |
| 3580 | Caramel Vanilla Frosty Swirl™ | 63.0 |
| 2164 | Cheese Baked Potato | 65.0 |
| 29 | Chili | 24.0 |
| 2165 | Chili & Cheese Baked Potato | 70.0 |
| 435 | Chili Cheese Fries | 49.0 |
| 2727 | Chocolate Chunk Cookie | 43.0 |
| 3659 | Chocolate Cold Brew with Cream | 19.0 |
| 315 | Chocolate Milk | 23.0 |
| 3839 | Classic Chicken Sandwich | 55.0 |
| 38 | Classic Chocolate Frosty® | 49.0 |
| 3271 | Cobb Salad | 18.0 |
| 44 | Coca-Cola® | 48.0 |
| 349 | Coca-Cola® Zero Sugar  | 0.0 |
| 3665 | Cold Brew with Cream and Sugar | 18.0 |
| 3922 | Cookie Dough Frosty Fusion®, Chocolate | 72.0 |
| 3921 | Cookie Dough Frosty Fusion®, Vanilla | 73.0 |
| 3718 | Crispy Chicken BLT | 34.0 |
| 3719 | Crispy Chicken Sandwich | 32.0 |
| 3836 | Dave's Double® | 37.0 |
| 3835 | Dave's Single® | 37.0 |
| 3837 | Dave's Triple® | 38.0 |
| 49 | Diet Coke® | 0.0 |
| 3717 | Double Stack™ | 25.0 |
| 154 | Dr Pepper® | 47.0 |
| 3174 | Egg & Cheese Biscuit | 34.0 |
| 337 | Fanta® Orange | 48.0 |
| 299 | Grilled Chicken Ranch Wrap | 40.0 |
| 325 | Hi-C® Flashin' Fruit Punch® | 51.0 |
| 3186 | Homestyle French Toast Sticks, 4 PC | 63.0 |
| 3187 | Homestyle French Toast Sticks, 6 PC | 79.0 |
| 2148 | Honest Kids® Fruit Punch | 8.0 |
| 2024 | Honey Buddy Chicken Biscuit | 48.0 |
| 2779 | Honey Butter Biscuit | 39.0 |
| 3715 | Jr. Bacon Cheeseburger | 24.0 |
| 3714 | Jr. Cheeseburger | 24.0 |
| 3905 | Jr. Cheeseburger Deluxe | 24.0 |
| 37 | Jr. Classic Chocolate Frosty® | 31.0 |
| 3730 | Jr. Hamburger | 24.0 |
| 2546 | Jr. Natural-Cut Fries | 28.0 |
| 276 | Jr. Vanilla Frosty® | 31.0 |
| 422 | Large All-Natural Lemonade | 86.0 |
| 333 | Large Barq's® Root Beer | 88.0 |
| 3598 | Large Brownie Batter Chocolate Frosty Swirl™ | 89.0 |
| 3595 | Large Brownie Batter Vanilla Frosty Swirl™ | 90.0 |
| 3586 | Large Caramel Chocolate Frosty Swirl™ | 94.0 |
| 3664 | Large Caramel Cold Brew with Cream | 37.0 |
| 3620 | Large Caramel Crunch Chocolate Frosty Fusion™ | 134.0 |
| 3619 | Large Caramel Crunch Vanilla Frosty Fusion™ | 134.0 |
| 3582 | Large Caramel Vanilla Frosty Swirl™ | 95.0 |
| 30 | Large Chili | 29.0 |
| 3661 | Large Chocolate Cold Brew with Cream | 38.0 |
| 40 | Large Classic Chocolate Frosty® | 80.0 |
| 268 | Large Coca-Cola® | 88.0 |
| 351 | Large Coca-Cola® Zero Sugar | 0.0 |
| 3245 | Large Cold Brew | 7.0 |
| 3667 | Large Cold Brew with Cream and Sugar | 38.0 |
| 3926 | Large Cookie Dough Frosty Fusion®, Chocolate | 134.0 |
| 3925 | Large Cookie Dough Frosty Fusion®, Vanilla | 135.0 |
| 269 | Large Diet Coke® | 1.0 |
| 2276 | Large Diet Dr. Pepper | 0.0 |
| 156 | Large Dr Pepper® | 86.0 |
| 339 | Large Fanta® Orange | 87.0 |
| 327 | Large Hi-C® Flashin' Fruit Punch® | 93.0 |
| 272 | Large Minute Maid® Light Lemonade | 4.0 |
| 23 | Large Natural-Cut Fries | 63.0 |
| 3608 | Large OREO® Brownie Chocolate Frosty Fusion™ | 113.0 |
| 3601 | Large OREO® Brownie Vanilla Frosty Fusion™ | 114.0 |
| 4049 | Large Peppermint Brownie Frosty Fusion®, Chocolate | 125.0 |
| 4048 | Large Peppermint Brownie Frosty Fusion®, Vanilla | 126.0 |
| 4043 | Large Peppermint Frosty Swirl®, Chocolate | 92.0 |
| 4040 | Large Peppermint Frosty Swirl®, Vanilla | 93.0 |
| 3257 | Large Regular Hot Coffee | 0.0 |
| 2622 | Large Seasoned Potatoes | 71.0 |
| 270 | Large Sprite® | 80.0 |
| 3938 | Large Sprite® Watermelon | 96.0 |
| 3592 | Large Strawberry Chocolate Frosty Swirl™ | 96.0 |
| 2003 | Large Strawberry Lemonade | 111.0 |
| 3589 | Large Strawberry Vanilla Frosty Swirl™ | 97.0 |
| 3658 | Large Vanilla Cold Brew with Cream | 36.0 |
| 277 | Large Vanilla Frosty® | 81.0 |
| 3930 | Large Watermelon Lemonade | 107.0 |
| 2764 | Maple Bacon Chicken Croissant | 48.0 |
| 421 | Medium All-Natural Lemonade | 72.0 |
| 332 | Medium Barq's® Root Beer | 70.0 |
| 3597 | Medium Brownie Batter Chocolate Frosty Swirl™ | 74.0 |
| 3594 | Medium Brownie Batter Vanilla Frosty Swirl™ | 75.0 |
| 3585 | Medium Caramel Chocolate Frosty Swirl™ | 78.0 |
| 3663 | Medium Caramel Cold Brew with Cream | 27.0 |
| 3618 | Medium Caramel Crunch Chocolate Frosty Fusion™ | 103.0 |
| 3617 | Medium Caramel Crunch Vanilla Frosty Fusion™ | 104.0 |
| 3581 | Medium Caramel Vanilla Frosty Swirl™ | 79.0 |
| 3660 | Medium Chocolate Cold Brew with Cream | 28.0 |
| 39 | Medium Classic Chocolate Frosty® | 61.0 |
| 45 | Medium Coca-Cola® | 69.0 |
| 350 | Medium Coca-Cola® Zero Sugar | 0.0 |
| 3244 | Medium Cold Brew | 5.0 |
| 3666 | Medium Cold Brew with Cream and Sugar | 27.0 |
| 3924 | Medium Cookie Dough Frosty Fusion®, Chocolate | 103.0 |
| 3923 | Medium Cookie Dough Frosty Fusion®, Vanilla | 104.0 |
| 50 | Medium Diet Coke® | 1.0 |
| 2275 | Medium Diet Dr. Pepper | 0.0 |
| 155 | Medium Dr Pepper® | 68.0 |
| 338 | Medium Fanta® Orange | 69.0 |
| 326 | Medium Hi-C® Flashin' Fruit Punch® | 73.0 |
| 144 | Medium Minute Maid® Light Lemonade | 3.0 |
| 22 | Medium Natural-Cut Fries | 47.0 |
| 3607 | Medium OREO® Brownie Chocolate Frosty Fusion™ | 89.0 |
| 3600 | Medium OREO® Brownie Vanilla Frosty Fusion™ | 90.0 |
| 4047 | Medium Peppermint Brownie Frosty Fusion®, Chocolate | 98.0 |
| 4046 | Medium Peppermint Brownie Frosty Fusion®, Vanilla | 99.0 |
| 4042 | Medium Peppermint Frosty Swirl®, Chocolate | 77.0 |
| 4039 | Medium Peppermint Frosty Swirl®, Vanilla | 78.0 |
| 3741 | Medium Pineapple Citrus Sparkling Energy | 60.0 |
| 2956 | Medium Pineapple Mango Lemonade | 86.0 |
| 3256 | Medium Regular Hot Coffee | 0.0 |
| 2621 | Medium Seasoned Potatoes | 56.0 |
| 55 | Medium Sprite® | 63.0 |
| 3933 | Medium Sprite® Watermelon | 69.0 |
| 3591 | Medium Strawberry Chocolate Frosty Swirl™ | 79.0 |
| 2002 | Medium Strawberry Lemonade | 97.0 |
| 3588 | Medium Strawberry Vanilla Frosty Swirl™ | 80.0 |
| 3657 | Medium Vanilla Cold Brew with Cream | 26.0 |
| 278 | Medium Vanilla Frosty® | 62.0 |
| 3929 | Medium Watermelon Lemonade | 84.0 |
| 3940 | Medium Watermelon Sparkling Energy | 72.0 |
| 316 | Milk | 10.0 |
| 137 | Minute Maid® Light Lemonade | 2.0 |
| 3606 | OREO® Brownie Chocolate Frosty Fusion™ | 65.0 |
| 3599 | OREO® Brownie Vanilla Frosty Fusion™ | 66.0 |
| 2928 | Parmesan Caesar Salad | 15.0 |
| 4045 | Peppermint Brownie Frosty Fusion®, Chocolate | 69.0 |
| 4044 | Peppermint Brownie Frosty Fusion®, Vanilla | 69.0 |
| 4038 | Peppermint Frosty Swirl®, Vanilla | 60.0 |
| 3740 | Pineapple Citrus Sparkling Energy | 42.0 |
| 2955 | Pineapple Mango Lemonade | 58.0 |
| 2957 | Pineapple Mango Lemonade | 109.0 |
| 2163 | Plain Baked Potato | 61.0 |
| 257 | Pure Life® Bottled Water | 0.0 |
| 2032 | Sausage Biscuit | 34.0 |
| 2033 | Sausage Gravy & Biscuit | 45.0 |
| 2062 | Sausage, Egg & Cheese Biscuit | 35.0 |
| 2763 | Sausage, Egg & Swiss Croissant  | 35.0 |
| 2767 | Simply Orange® Juice | 39.0 |
| 3243 | Small Cold Brew | 4.0 |
| 2274 | Small Diet Dr. Pepper | 0.0 |
| 21 | Small Natural-Cut Fries | 35.0 |
| 4041 | Small Peppermint Frosty Swirl®, Chocolate | 60.0 |
| 3255 | Small Regular Hot Coffee | 0.0 |
| 2036 | Small Seasoned Potatoes | 39.0 |
| 54 | Small Sprite® | 44.0 |
| 3834 | Son of Baconator® | 35.0 |
| 25 | Sour Cream and Chive Baked Potato | 63.0 |
| 3840 | Spicy Chicken Sandwich | 55.0 |
| 3932 | Sprite® Watermelon | 45.0 |
| 3590 | Strawberry Chocolate Frosty Swirl™ | 62.0 |
| 2001 | Strawberry Lemonade | 60.0 |
| 2726 | Sugar Cookie | 44.0 |
| 3559 | Taco Salad | 39.0 |
| 3656 | Vanilla Cold Brew with Cream | 17.0 |
| 279 | Vanilla Frosty® | 49.0 |
| 3928 | Watermelon Lemonade | 57.0 |
| 3939 | Watermelon Sparkling Energy | 48.0 |

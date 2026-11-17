package ca.weeklydeals.app.data.deals

import kotlinx.coroutines.CancellationException

/**
 * One hand-picked Amazon.ca product in the cover catalogue (backlog #53). It carries no price:
 * a typed price goes stale, so the card says "See today's price" and Amazon shows the live one.
 */
data class GroceryDeal(
    val id: String,
    val asin: String,
    val name: String,
    val unit: String,
    val category: String,
    val description: String,
    val imageUrl: String = "",
    val sampleDiscountPercent: Int = 0,
)

enum class DealOrigin(val label: String) {
    LIVE("Online collection"),
    CACHE("Saved deals · offline"),
    DEMO("Bundled collection"),
}

data class DealLoadResult(val deals: List<GroceryDeal>, val origin: DealOrigin)

fun interface DealSource {
    suspend fun fetch(): List<GroceryDeal>
}

interface DealCache {
    fun read(): List<GroceryDeal>?
    fun write(deals: List<GroceryDeal>)
}

/** Amazon product IDs are 10 upper-case letters or digits. */
private val ASIN = Regex("^[A-Z0-9]{10}$")

fun isValidAsin(asin: String): Boolean = ASIN.matches(asin)

/** Bundled public catalog metadata. Photos load from Amazon; percentages are explicitly fictional sample offers. */
object DemoDeals {
    val products: List<GroceryDeal> = listOf(
        GroceryDeal("B0BS1QCFHX", "B0BS1QCFHX", "Sony WH-CH720N Headphones", "Wireless, noise cancelling", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/51rpbVmi9XL._SL600_.jpg", 10),
        GroceryDeal("B0CSDVLYVS", "B0CSDVLYVS", "Pampers Swaddlers Diapers", "Size 2, 144 count", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/81kTpeOh6HL._SL600_.jpg", 25),
        GroceryDeal("B08D6J85L8", "B08D6J85L8", "Tcamp Colour Changing Lights", "105 ft, 300 LED lights", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/811C7U5gbjL._SL600_.jpg", 40),
        GroceryDeal("B010BRDUOE", "B010BRDUOE", "Quaker Life Original Cereal, 450 g", "450 g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81FxeCxT3XL._SL600_.jpg", 20),
        GroceryDeal("B010BRDTMM", "B010BRDTMM", "Quaker Oatmeal Squares Cereal, 500 g", "500 g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81YZ9Td7nzL._SL600_.jpg", 35),
        GroceryDeal("B00FOHS560", "B00FOHS560", "Quaker Life Original Cereal, Multi-Pack, 450g (Pack of 12)", "450g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81JFizB59KL._SL600_.jpg", 15),
        GroceryDeal("B08ZNW5MTS", "B08ZNW5MTS", "Quaker Life Cinnamon Whole Grain Cereal, 455g", "455g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/7146TRKHm6L._SL600_.jpg", 30),
        GroceryDeal("B00LM8WS18", "B00LM8WS18", "Post Shreddies Original Cereal, Whole Grain, High Fibre, 1.24kg", "1.24kg", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81jshZ3FfuL._SL600_.jpg", 10),
        GroceryDeal("B0CW9YJMRW", "B0CW9YJMRW", "Post Honey Shreddies Cereal, Whole Grain, High Fibre, 635g", "635g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81okbB+qt9L._SL600_.jpg", 25),
        GroceryDeal("B0BR8FYVV7", "B0BR8FYVV7", "Kellogg's* Mini-Wheats* Cereal Original Family Size, 650 g", "650 g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81tchH-rWKL._SL600_.jpg", 40),
        GroceryDeal("B084ZPFCGY", "B084ZPFCGY", "Oatmeal Crisp - Family Size Pack - Triple Berry Cereal Box, Whole Grain is the First Ingredient, 570 Grams Package", "570 Grams", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81I+pL+dF6L._SL600_.jpg", 20),
        GroceryDeal("B07F1DDN8D", "B07F1DDN8D", "Quaker Life Multigrains Cereal, Multi-Pack, 425g (Pack of 12)", "425g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81YubJqVHuL._SL600_.jpg", 35),
        GroceryDeal("B01LWU9LB5", "B01LWU9LB5", "CHEERIOS - JUMBO SIZE PACK Cereal Box, Original, Whole Grain is the First Ingredient, No Artificial Colours, No…", "See details and options", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81+UF6CeiTL._SL600_.jpg", 20),
        GroceryDeal("B0CGCNXJGZ", "B0CGCNXJGZ", "Quaker Oatmeal Squares Maple & Brown Sugar Flavour Crunchy Oat Cereal, 500g", "500g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/81xUpRHACQL._SL600_.jpg", 35),
        GroceryDeal("B010BRDTKO", "B010BRDTKO", "Quaker Corn Squares Cereal, 375 g", "375 g", "Pantry", "A breakfast and pantry find. Check Amazon for ingredients, pack size, current price and availability.", "https://m.media-amazon.com/images/I/71Xcfpy07WL._SL600_.jpg", 15),
        GroceryDeal("B0002E2GQU", "B0002E2GQU", "Lavazza Crema E Aroma Whole Bean Coffee Blend, Medium Roast, 1 kg Bag , Balanced medium roast with an intense,", "1 kg", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/7136P+GaSuL._SL600_.jpg", 30),
        GroceryDeal("B000SDKDM4", "B000SDKDM4", "Lavazza Super Crema Whole Bean Coffee Blend, Medium Espresso Roast, 2.2 Pound (Pack of 1) Authentic Italian, Blended…", "See details and options", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/71oJ1yoS-xL._SL600_.jpg", 10),
        GroceryDeal("B00LM8W0U2", "B00LM8W0U2", "Tetley Chai Vanilla Tea, Black Tea - 20 Tea Bags, 40 Grams, Contains Caffeine, Kosher", "40 Grams", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/61rMUXDZcLL._SL600_.jpg", 25),
        GroceryDeal("B00FEAHVDA", "B00FEAHVDA", "Twinings Pure Green Tea, 20 Count (Pack of 6)", "20 Count", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/81wb1ntA-cL._SL600_.jpg", 40),
        GroceryDeal("B082VXLF3H", "B082VXLF3H", "Lavazza Crema E Gusto Whole Bean Coffee Dark Roast 1 kg Bag, Authentic Italian, Full-Bodied with Spice Notes, 1 kg", "1 kg", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/61q6Ii9ahGL._SL600_.jpg", 20),
        GroceryDeal("B07Q37YLQT", "B07Q37YLQT", "Kimbo Crema Intensa Whole Bean Espresso | Med Dark Roast 11/13 | 1 Kg", "1 Kg", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/71hAn4bhgIL._SL600_.jpg", 35),
        GroceryDeal("B08T3JYR52", "B08T3JYR52", "Starbucks Pike Place Whole Bean Medium Roast Coffee, 907 Gram", "907 Gram", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/71lebOLmayL._SL600_.jpg", 15),
        GroceryDeal("B07PFXCG9M", "B07PFXCG9M", "Lavazza Crema E Aroma Whole Bean Coffee Blend, Medium Roast, 6 x 1 kg Bags, Balanced medium roast with an", "1 kg", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/81Li+kROcNL._SL600_.jpg", 30),
        GroceryDeal("B0C78PZB66", "B0C78PZB66", "Caffe Borbone Whole Bean Coffee, Espresso Intenso, Medium Roast, Full-Bodied and Strong, Premium Robusta Coffee…", "See details and options", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/71C2h5dtBLL._SL600_.jpg", 10),
        GroceryDeal("B00AE229DA", "B00AE229DA", "Kicking Horse Coffee, Whole Bean, 1 lb - Certified Organic, Fairtrade, Kosher Coffee, Grizzly Claw - Dark Roast, 454 g", "454 g", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/61Mh7ytsPlL._SL600_.jpg", 30),
        GroceryDeal("B081J91X3D", "B081J91X3D", "Club Coffee Craft Roasters Creamy Caramel - Flavoured Light Roast Single Serve Coffee K-Cup Pods, Compostable Coffee…", "20 Count", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/51+AQugDXmL._SL600_.jpg", 10),
        GroceryDeal("B07KWXWLLK", "B07KWXWLLK", "Espresso Coffee Pods, Variety Pack 100 For Nespresso Original Line Machines", "See details and options", "Drinks", "Explore this coffee or tea selection. Check the listing for preparation, pack size and current availability.", "https://m.media-amazon.com/images/I/816mBJi7P3L._SL600_.jpg", 25),
        GroceryDeal("B0088LR592", "B0088LR592", "Oxo 0719812035215 Good Grips 3-in-1 Avocado Slicer, Green, Multi", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/61COEY4FndL._SL600_.jpg", 40),
        GroceryDeal("B00CRYJI1E", "B00CRYJI1E", "HENCKELS Stainless Steel Cooking Soup Ladle", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/51L8LnenFxL._SL600_.jpg", 20),
        GroceryDeal("B00FYL4MY0", "B00FYL4MY0", "OXO Good Grips Egg Slicer, White/Black", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/71S2fb0aWzL._SL600_.jpg", 35),
        GroceryDeal("B01NH0EIDV", "B01NH0EIDV", "Joseph Joseph 7020102GR Helix Garlic Press-Green Medium", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/41Y6WgsnkNL._SL600_.jpg", 15),
        GroceryDeal("B0CYG4BVN2", "B0CYG4BVN2", "Badiano Silicone Cooking Spoon for Nonstick Cookware, Multi-function,11.4in", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/71ESkrk8-JL._SL600_.jpg", 30),
        GroceryDeal("B0GTTSZL33", "B0GTTSZL33", "Kitchen Collapsible Colander Set with Draining Base, Edge of Sink Strainer - Space-Saving Food-Grade Silicone Basket…", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/613NhykQo+L._SL600_.jpg", 10),
        GroceryDeal("B0CHTPH61F", "B0CHTPH61F", "Starfrit Cubing Pro Mandoline Slicer & Dicer, 4 Blades, 10 Settings, White", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/716d-aols2L._SL600_.jpg", 25),
        GroceryDeal("B0G2RV4LBD", "B0G2RV4LBD", "KITCHENDAO Replaceable Egg Slicer with Stainless Steel Wires, Egg Cutter for Hard-Boiled Eggs, Dual-Direction…", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/6199VIismSL._SL600_.jpg", 40),
        GroceryDeal("B0FKMSK8WD", "B0FKMSK8WD", "Anatole Professional French Fry Cutter Potato Slicer 1/2'' Blade", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/71nD9uRFA1L._SL600_.jpg", 20),
        GroceryDeal("B0H34GP393", "B0H34GP393", "2026 New Premium Vegetable Peeler with Wooden Handle and Bottle Opener, Multi-Functional Vegetable Peeler for…", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/517mSBIXGKL._SL600_.jpg", 40),
        GroceryDeal("B0DHVZYR5T", "B0DHVZYR5T", "3-in-1 Watermelon Slicer and Fork Cutter - 2024 Upgraded Stainless Steel Fruit Cutter Tool, Quickly Cut Watermelon…", "See details and options", "Home & Kitchen", "A find for your home or kitchen. Review dimensions, materials and options on the product page.", "https://m.media-amazon.com/images/I/51QBH4YMx1L._SL600_.jpg", 20),
        GroceryDeal("B00940DUEK", "B00940DUEK", "OXO 1334280CM Compact Dustpan and Brush Set", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/61vYtWuEhrL._SL600_.jpg", 35),
        GroceryDeal("B00940DV6W", "B00940DV6W", "Oxo 1335180CM Microfiber Hand Duster", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/61wijq4RfFL._SL600_.jpg", 15),
        GroceryDeal("B003M8GMS6", "B003M8GMS6", "Oxo 1285700CM Deep Clean Brush Set", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/51sc-N1tGAL._SL600_.jpg", 30),
        GroceryDeal("B07YCYZQVJ", "B07YCYZQVJ", "Amazon Basics All Purpose Rectangular Scrub Brush, 2-pack, White & Black", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/61fpYZoUVqL._SL600_.jpg", 10),
        GroceryDeal("B0957ZYBLF", "B0957ZYBLF", "Peleg Design Dustache Small Dustpan and Brush Set – Mini Broom and Dustpan with Mustache Design, Compact Cleaning…", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/51dOsYrHpIL._SL600_.jpg", 25),
        GroceryDeal("B07N1T38L6", "B07N1T38L6", "Amazon Basics Dustpan Broom Set, Blue and White", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/51Q0GZxz6HL._SL600_.jpg", 40),
        GroceryDeal("B0DMNV9KJG", "B0DMNV9KJG", "MR.SIGA Dustpan and Brush Set, Bamboo Handle, Black, 1 Set", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/71DLMMekC4L._SL600_.jpg", 20),
        GroceryDeal("B07N1QTQV4", "B07N1QTQV4", "Amazon Basics Heavy-Duty Broom, Blue and White", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/71c7EboTB0L._SL600_.jpg", 35),
        GroceryDeal("B08KZXKB27", "B08KZXKB27", "Dust Pan Broom Brush Set - Mini Dust Pans with Brush, Dust Pan and Brush Set for Table, Keyboard, Pets,", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/51jYVZt8kUL._SL600_.jpg", 15),
        GroceryDeal("B0DQTN3YGZ", "B0DQTN3YGZ", "Broom and Dustpan Set with 54\" Long Handle, 180 Degree Rotating Broom and Dust pan with Comb Teeth, Indoor Broom", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/71hSESQDLxL._SL600_.jpg", 30),
        GroceryDeal("B0FJ85CP2K", "B0FJ85CP2K", "Cleangor Vegetable Brush, Black Stiff Bristles & White Soft Bristles", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/615dFsJQ5AL._SL600_.jpg", 15),
        GroceryDeal("B0BXKTKW38", "B0BXKTKW38", "JEHONN Dustpan and Brush Set with 54 Inch Long Handle, Tall Sweeping Broom with 180 Degree Swivel Head, Unique Garden", "See details and options", "Household", "A practical household find. Check product details and suitability for your surfaces before ordering.", "https://m.media-amazon.com/images/I/71P0NyA8b4L._SL600_.jpg", 30),
        GroceryDeal("B079KFB4NR", "B079KFB4NR", "OXO Tot Transitions Straw Cup, Teal, 9 Ounce", "See details and options", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/51zeMrPDNeL._SL600_.jpg", 10),
        GroceryDeal("B0BJ13XWDD", "B0BJ13XWDD", "Pampers Aqua Pure Baby Wipes, 99% Water, Fragrance Free, 672 Baby Wipes Total (12X Flip-Top Packs)", "See details and options", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/71PJxO8J0YL._SL600_.jpg", 25),
        GroceryDeal("B0752WW3ZY", "B0752WW3ZY", "Pampers Baby Dry Diapers, Size 2, Absorbent Disposable Diapers, 1 Pack (Count of 180)", "1 Pack", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/71zKSiFoM5L._SL600_.jpg", 40),
        GroceryDeal("B0FJBH5MLB", "B0FJBH5MLB", "Pampers Baby Dry Ultra Diapers, Size 2 (12-18 lbs), 120 Count, Absorbent Disposable Diapers", "120 Count", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/71TO-9rgGrL._SL600_.jpg", 20),
        GroceryDeal("B0DJWR74XH", "B0DJWR74XH", "Huggies Size 2 Diapers, Snug & Dry Baby Diapers, Size 2 (12-18 lbs), 234 Count, Packaging May Vary", "234 Count", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/819ivo9LraL._SL600_.jpg", 35),
        GroceryDeal("B0GKCWYXD9", "B0GKCWYXD9", "Pampers AMORE, Size 2, Our Best Diaper, 1 Pack (Count of 74)", "1 Pack", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/81aKcOTDejL._SL600_.jpg", 15),
        GroceryDeal("B0GKBGNFBY", "B0GKBGNFBY", "Pampers AMORE, Size 2, Our Best Diaper – Hypoallergenic & Fragrance Free, Up to 100% Leakproof, Soft as Cashmere, 1", "1 Pack", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/81j-j8wxCXL._SL600_.jpg", 30),
        GroceryDeal("B07VY9JFR1", "B07VY9JFR1", "HUGGIES Little Snugglers Baby Diapers, Size 2, 12-18 Lb., 148 Count", "148 Count", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/81XtS-e-jIL._SL600_.jpg", 10),
        GroceryDeal("B0D45T83NF", "B0D45T83NF", "Nora's Nursery Morning Dew Cloth Diapers 7 Pack with 7 Inserts & 1 Wet Bag - Waterproof Cover, Washable, Reusable", "7 Pack", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/81RQONyfUiL._SL600_.jpg", 25),
        GroceryDeal("B09PQJDGZL", "B09PQJDGZL", "Biodegradable Bamboo Diaper Liners, 600 sheets, 6 rolls x 100 sheets, For Cloth Baby Diapers, Disposable, Unscented,…", "See details and options", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/71fF2YQqbnL._SL600_.jpg", 40),
        GroceryDeal("B072BGBM7R", "B072BGBM7R", "ALVABABY Baby Swim Diaper Reusable Toddler Boy Girl Swim Diapers Adjustable Washable 2 Pack 0-2T for Swimming…", "2 Pack", "Baby", "Review age, size, materials and care instructions on Amazon before choosing an item for your family.", "https://m.media-amazon.com/images/I/71tGt0AGLyL._SL600_.jpg", 25),
        GroceryDeal("B0FD9KMFML", "B0FD9KMFML", "Case Compatible with Tune 510BT 520BT 720BT 770NC 670NC, Sony WH-CH720N WH-CH520 Noise Canceling Wireless…", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/71wAe3kZsvL._SL600_.jpg", 40),
        GroceryDeal("B0CTBCDD6D", "B0CTBCDD6D", "JBL Tune 720BT - Wireless Over-Ear Headphones with JBL Pure Bass Sound, Bluetooth 5.3, Up to 76H Battery Life and", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/61EL2AKKcBL._SL600_.jpg", 20),
        GroceryDeal("B0BS1QB15L", "B0BS1QB15L", "Sony WH-CH520 Wireless Headphones Bluetooth On-Ear Headset with Microphone, White", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/41PA8xgXx4L._SL600_.jpg", 35),
        GroceryDeal("B0C3KWT5V6", "B0C3KWT5V6", "Anker soundcore Q20i Hybrid ANC Headphones, 40H Playtime, Bluetooth 5.0", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/71drLqUR7QL._SL600_.jpg", 15),
        GroceryDeal("B0DH4CLDTX", "B0DH4CLDTX", "XANAD Hard Case for Sony WH-CH720N/ WH-CH520/ WH-CH730 / WH-CH530 Headphones, Pink", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/71ABF2-fcAL._SL600_.jpg", 30),
        GroceryDeal("B0GHYKY79N", "B0GHYKY79N", "JBL Go 5 - Ultra-Portable Waterproof & Drop-Proof Speaker with JBL Legendary Sound & Ambient Edge Lighting, AirTouch…", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/81PNJk-fBLL._SL600_.jpg", 10),
        GroceryDeal("B0CGR586KV", "B0CGR586KV", "Sennheiser ACCENTUM Wireless Bluetooth Headphones - 50-Hour Battery Life, Audio, Hybrid Noise Cancelling (ANC),…", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/71St1R5DFGL._SL600_.jpg", 25),
        GroceryDeal("B0CR9R3PJY", "B0CR9R3PJY", "Bluetooth Headset with Microphone, Trucker Headset Bluetooth Wireless Noise Cancelling & Mute Button, 55 Hours…", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/61r9AK4vkrL._SL600_.jpg", 40),
        GroceryDeal("B0CH17X7FS", "B0CH17X7FS", "Noise Cancelling Headphones for Adults, Bluetooth Headphones with Mic", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/611m3p6H+1L._SL600_.jpg", 20),
        GroceryDeal("B0F5PXZYWB", "B0F5PXZYWB", "Edifier ES850NB Active Noise Cancelling Over-Ear Headphones, Brown", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/71I1Pe8ViEL._SL600_.jpg", 35),
        GroceryDeal("B0CS6TQXPX", "B0CS6TQXPX", "Bluetooth Headset with Dual Microphone Noise Cancelling for Computer", "See details and options", "Electronics", "Check specifications, device compatibility, included accessories and current availability on Amazon.", "https://m.media-amazon.com/images/I/61LwbuDkguL._SL600_.jpg", 15),
    )
}

/** Server data wins; a saved copy or bundled demo set keeps the cover useful offline. */
class DealRepository(
    private val source: DealSource?,
    private val cache: DealCache,
) {
    suspend fun load(): DealLoadResult {
        val liveDeals = try {
            source?.fetch().orEmpty().validated()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }
        if (liveDeals.isNotEmpty()) {
            runCatching { cache.write(liveDeals) }
            return DealLoadResult(liveDeals, DealOrigin.LIVE)
        }

        val cachedDeals = runCatching { cache.read().orEmpty().validated() }.getOrDefault(emptyList())
        return if (cachedDeals.isNotEmpty()) {
            DealLoadResult(cachedDeals, DealOrigin.CACHE)
        } else {
            DealLoadResult(DemoDeals.products, DealOrigin.DEMO)
        }
    }

    private fun List<GroceryDeal>.validated(): List<GroceryDeal> =
        distinctBy(GroceryDeal::id).filter { deal ->
            deal.id.isNotBlank() && isValidAsin(deal.asin) && deal.name.isNotBlank() &&
                deal.category.isNotBlank()
        }
}

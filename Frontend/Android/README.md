# NetLet for Android

The shop as a native Android app: Kotlin and Jetpack Compose, a third client
of the same API as the website and the iPhone app. It speaks tRPC to
`https://netlet.net` with NetLet's own session cookie, and reads the words,
the departments, the pictures and the font from the iPhone app's exported
files (`Frontend/iOS/NetLet/Resources`, written from `Shared/` by
`pnpm ios:resources`), so the three can never say different things.

## Build

Needs JDK 17 and the Android SDK (platform 35).

```sh
cd Frontend/Android
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest -Proborazzi.test.record=true   # pictures in app/build/shots
```

`-PnetletDemo=true` makes a debug build answer from the recorded demo answers
instead of the network, as the iPhone app's `-NetLetDemo` does.

The GitHub workflow `Android` builds it on every push that touches it and
keeps the debug APK (`netlet-android-debug`) and the screens drawn in both
languages (`android-previews`). It signs the APK with NetLet's own key when
the repository's four `ANDROID_KEY…` secrets hold it, so each APK installs
over the last and Google's sign-in knows the app (`docs/ANDROID-SIGNING.md`);
without them the runner's own key signs, which changes every run.

Its icon is NetLet's logo on white, as the iPhone's: an adaptive icon (a
white background, the logo inside the launcher's safe circle) with a themed
icon of the logo's shape, made from the owner's file at every density
(`res/mipmap-*`).

The tests run Robolectric offline, against the copy of Android's classes
Gradle fetches into `app/build/robolectric-jars` (`robolectricRuntime` in
`app/build.gradle.kts`), so they need no download of their own once Gradle
has its dependencies.

## What is in it

The shop (pages that slide a little along the reading line as they open and close, tabs that fade through, content that fades in as it arrives, tiles that give under a finger, a heart that beats for its own press and a stepper whose count rolls; a tab bar that steps out of the way on a scroll down and back on a scroll up; a search field that turns through the shop's own departments, brands and kinds of product; home with the website's front door — a large tile of the pictures NetLet's administrator uploads on the portal's Home banner (NetLet's own story until there are some), with no words on it, each opening the page it was given, and New arrivals and Deals under it, each named by its pill — the products stores sponsored and the paid banners, Deals picked for you and Picked for you, the newest guides, and its seasons and occasions, an occasion's page, Categories, a department and its subcategories, each chip with its picture (with its paid placements above its grid), Deals,
search — each with Sort and Filter at the top, the filter chips under them (a subcategory's own, then Store, Brand and Price) and a sheet of every filter — every brand and each brand's products, the refurbished section, a product page with its catalogues shown open, its size guide, "See it on you" where NetLet offers it, warranty and installation, its price for the quantity chosen, the sets it is part of (cheaper together, added to the bag whole) and what shoppers bought with it, and Add to cart beside Buy now, which checks out that item alone and leaves the rest of the bag in it; a card held opens a preview of its product over the page, and "Buy N now" sits under its price once it is in the bag; and the bag by store with where it goes, each store's delivery type, address, day and time, each line's menu with where it goes and a better price, Saved for later, a note when the bag was left for more than a day, and the total and Checkout floating over the tab bar while the page's own is out of reach), NetLet Groceries (NetLet's logo in green with "Grocery" under it, on top of "Need help?", gone while the home page scrolls down, switching the home tab to the grocery products alone, under a green band, with their aisles and their own search, and back to NetLet), the opening (NetLet's logo springing in on white, then its roof zooming open onto the shop, with the iPhone's sound; the old roof-on-navy logo is gone from the launch, the lock screen, the Groceries button and the widgets), the Deals tab's burst (the red bag leaping out of the tab and throwing its deals, on the first press after opening and every twentieth, with its sound), the order placed (the disc springing in, the tick drawing itself and the brand's colours flying out, with the iPhone's sound), a tutorial a new install opens on (five pages acted out in the shop's own controls, Skip and the language on every page, ending on Create account, Sign in or Start shopping, and "How to use the app" under Help and information to see it again), searching by voice (the phone's own recogniser, the words written into the field to be read before anything is searched) and by a photo taken or chosen (shrunk on the phone and read by NetLet AI into words for the field), "Find similar" on a product's photo (a search for that kind of thing in its department) and "Refine with NetLet AI" under the suggestions and the results, each of Categories, the Deals page, the refurbished section, the account and the cart searching itself, the shop's assistant ("Need help?" over the shopping pages: a conversation with NetLet AI streamed from the gateway, about the product on screen where there is one, its searches drawn as the shop's own shelves; a welcome greeting the shopper by their time of day and first name with four questions as cards, each answer read aloud by the phone's own voice where it has one, shared, copied or asked again, the last question put back in the box to change, and a tap when an answer comes whole; and "Ask about this product" on a product's page), a "Today's deals" home screen widget (small, medium and large, each deal opening its product and "View all" the Deals tab, in the app's language) and a "Your order" one (where the newest order is and its four steps, opening it), orders on their way on the lock screen and in the notifications (up to three, silent, opening the order, with NetLet's whole logo as the status bar icon; asked for on an opened order on its way, switched off in Preferences), signing in and creating an account (Continue with Google once the server says Android is set up for it, docs/ANDROID-SIGNING.md, and with a fingerprint or a face, offered once after signing in some other way and kept on "Your profile", where NetLet can also be set to open only with a fingerprint, a face or the phone's own lock),
checkout (a discount code, a gift card and NetLet points as three round icons, each opening its own box, and each product's own code on its line) and the orders (each with its receipt as a PDF), and most of the account (the page itself as the iPhone's: the bell, the name's card, four tiles, Quick settings, the rows and Payment methods, whose Add opens a preview of saving a card (PayPal went on the owner's word): the card's network recognised from its number as it is typed, with the Visa, Mastercard and American Express marks, and Save off until a provider is connected): Saved items and the
wishlists (two tiles, Public and Private; each list's card with its newest photos and round presses; new lists, sharing, the number family find them by, changed with a pencil and removed with a bin that asks first; a private list asking no name for visitors and no notes; each item's note, moved to the other kind or to Saved; the saved products to add), Frequently bought, the address book (a new address placed with a pin on the map, which fills its boxes, and read back before it is saved; each address edited, and the default one marked and chosen, which the cart and checkout start from), the notices, your profile
(the photo, the password and deleting the account included), membership bought with
points, the Wallet,
Preferences (with Light, Dark or the phone's own appearance — every screen in the iPhone's dark colours, the invoice kept on white paper — haptic feedback on or off and the cache cleared), prices in another currency, asking a seller for a better
price, Subscribe & Save, Auto purchase, the affiliate programme and sharing, the browsing history, My orders searched and narrowed (by a status or the returns, the last 30 days or 3 months, two days of one's own or a year), the driver followed live on an order on its way (the minutes and a map, while they share where they are), each item of an order with a band saying where it is (its four steps, the store's estimate, and Track order, Rate or Edit your review), editing an order by choosing its items (a bar of every act they allow: return or refund, warranty, a lower quantity or an item taken out at a quoted figure, a new delivery address, buy again, help, cancelling), returns (where each stands on its item, and withdrawing one nobody has collected), warranty claims on what arrived (with photos), rating what arrived (with photos), rating each delivery on its speed, the package's condition and the courier's conduct, reporting damage in transit to the delivery company, buying somebody a present off their wishlist (found by their number or name, or opened by its link; a present claimed and bagged in one press, with who it is from), each store's own page and every store (its profile, its shelf narrowed by department, its own search and a sort, its reviews; reached from "Sold by", "Shop by store" on a search or a department, and the search's quick links), the help centre (a question box answered from the help page, what happened answered from the shopper's own order, with its acts done on Confirm and a person handed
what was done; finding an order by its number and email; the answers to what people ask most), help
from NetLet and the shop's step-by-step guides; the terms, the privacy policy, the seller agreement and the returns policy; and
Sell with us, the seller application with its papers and NetLet's contract to sign. The
seller portal is all there, behind the owner's device check for an administrator: its front page (the dashboard, for a rank that reads the money), the co-pilot, the orders desk, the products
list, the stock page, adding a product (with Generate with AI and the Arabic name's draft), the product editor (details,
new or refurbished, its views, photos (each shown as taken, fixed and squared by NetLet AI before one is chosen, and the maker's own images found from its page), its catalogues (made smaller on the phone when over 5 MB), variants, delivery and specifications, the size chart, warranty and installation, tax, affiliates, commission or a store's proposal, the store it is in, and deleting it), the returns desk, price requests, payouts, discount
codes and gift cards, the store's team, ways to pay and documents,
product views, bundles, importing a spreadsheet, warranty claims, damage
claims, the review queue (with the catalogues waiting), commission, the help inbox, finance,
invoices, the audit trail, the feature switchboard, standing
orders, people, membership, affiliates, fraud watch, seller applications, stores, Fulfilled by NetLet, paid placements, sponsored products, the dispatch board (a driver sharing their location from it, and the shopper's QR read by the camera at the door), the owner's devices, NetLet's team, the subcategory pictures, the home page's banner pictures, the occasions, the guides and the delivery companies — every page of the web's portal menu — and the portal's search across its pages, products, orders, stores, people, returns and codes. An order says how it is paid and can be paid online instead on NetLet's test page, shows the QR and code for the door while a parcel is on its way, and lists its invoices, each opening the document, its PDF
and the public page that checks it.

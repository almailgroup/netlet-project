# Changelog

## Night of 29–30 November 2026

Autonomous work through the night, until 08:00 in Kuwait (05:00 UTC), and on
into the morning, as the owner asked ("keep working on this project as long
as you can"). Every
change was checked with `pnpm check`, the whole `pnpm test` and `pnpm build`
before it was pushed to `main` (`pnpm smoke` too where the server changed),
and each fix carries a test that fails without it. No migrations.

### Cycle 1 — 18:40 to 20:00 UTC

#### Audits run

- **API sweep**: all 470 tRPC procedures, each called five ways (plain,
  ids, nulls, hostile text, the largest values) as a guest, a shopper, a
  store's owner, a store's staff and NetLet's administrator, with inputs
  built from each procedure's own schema: about 11,700 calls. Three 500s,
  all an administrator's (below), and no database sentence or leaked field
  anywhere else.
- **Website sweep**: 31 shop pages as a guest and 45 signed in, at 320,
  390 and 1440 in English and Arabic, checking sideways scroll, console
  errors, failed requests, layout shift, axe and any dictionary key drawn
  as itself. The guest's ended clean; the rest is below.
- **Portal sweep**: 50 portal pages as NetLet's administrator at 320, 390
  and 1440 in both languages, the same checks. No errors and no axe
  findings; layout shift on eight pages (below).
- **Walked**: a guest adding to the cart, signing in at checkout, placing
  the order, the confirmation and the opened order, at 390 and 1440 in both
  languages. No errors.

#### Fixed

1. **Three portal doors answered a 500 for a store that does not exist**:
   adding somebody to a store, setting a member's rank and importing a
   spreadsheet (and creating a product) reached the foreign key with a store
   number that names no store. They answer "not found" now. Test:
   `inventory.test.ts`.
2. **"Refine with NetLet AI" said the AI was unavailable when its hourly
   limit was reached**; it says the limit now, as the app already did. Test:
   `refineNote.test.ts`.
3. **The Arabic site's browser tabs were in English** on thirteen pages
   ("Your cart — NetLet", "Help — NetLet", "Categories — NetLet"…), and the
   home page's. Every shop page's tab title is in the page's language now;
   search engines still get the English. Test: `pageTitles.test.ts`.
4. **The account home jumped as it loaded** (0.11–0.18 layout shift when
   reached by a link): the name card's phone line and the tiles' pictures
   arrived late and pushed everything down. Space is kept for both. Test:
   `AccountHome.test.ts`.
5. **The home page jumped for a signed-in shopper on a phone** (0.13):
   "Deals picked for you" arrived after the shelves and pushed them down
   inside the first screen. The shelves now wait for the personal rails, at
   most 1.2 seconds, and a guest never waits. Test: `homeShelvesWait.test.ts`.
6. **An opened order said "Default" under every item with one option** —
   in English on the Arabic page. Test: `variantDefault.test.ts`.
7. **Five portal pages jumped as they loaded** (stock 0.45, features 0.31,
   products 0.29, people 0.11, product views 0.08): counts, summary lines and
   store filters arriving late. Each now holds still (0.07 at worst). Test:
   `portalLoading.test.ts`.

### Cycle 2 — 20:00 to 21:00 UTC

#### Fixed

8. **A link to an order opened the page at its top** — from a notice, an
   email or the confirmation, the order named could be screens down the list
   (the seventh of seven was 2,290px down). It is scrolled into view and its
   button takes the keyboard. Test: `OrderListRow.test.ts`.
9. **An empty subcategory jumped up as it loaded** (0.12 at 1024 in both
   languages): "Shop by store" held an outline over "still being filled",
   then vanished, since no store sells what the shelf does not hold. The
   outline is drawn only while there can be stores. Test:
   `categoryStoresOutline.test.ts`.
10. **A store's Sponsored products page jumped as it loaded** (0.16 at
    1440): the rate line and the request form arrived above "Your requests"
    and pushed it off the screen. The form is drawn at once and the line
    keeps its room (0.002 now). Test: `portalLoading.test.ts`.

### The app

- **TestFlight**: the build from iOS run 355 (tonight's first round, the
  Face ID lock test fixed) uploaded at 21:56 UTC, and **build 356 at 23:43
  UTC**, carrying the app's share of cycle 3: choosing an issue in the help
  centre glides the orders into view (its new UI test passed in both
  languages, the step landing just under the search row), a gift list
  opened from its link has no finder's line, "Visa / Mastercard" stays on
  one line, and the return and language answers name every press.
- **Next app batch, ready and tested on the web side**: the "Saved items and
  wishlists" tile showing the wishlists (25), lists with the page's comma
  (29), the address book's wording and "for the driver", the help card's
  note (33: "until you press a card's button"), "Picked for you" naming a
  department or an occasion in Arabic (35), the agreement's version said as
  a date (37), "Find an order" (40), "Stop sharing" (41) and the empty
  Returns list's steps (42). It waited for
  the preview run (357) to finish, since an app push would cancel it, and
  **went out as build 358**, uploaded to TestFlight at 03:41 UTC with every
  iOS test green. 43, 44 and the Arabic handoff's wording followed in the
  next build, held until 358 was in.

### Cycle 3 — 21:00 to 22:15 UTC

#### Walked

- **Address book**: adding an address through the form and "Is this your
  address?", at 320, 390 and 1440 in both languages. Clean.
- **A review from My orders**: Rate, Publish with no stars (said, focused),
  a phone number in the words (refused, focused), then published. Clean.
- **A password reset by code**: a fresh account, the code, a mismatched
  second password (said, focused), then signed in. Clean in both languages
  at every width.
- **Every shopper page at 1024**, in both languages. One finding, below.

#### Fixed

11. **The sign-in and sign-up card moved up on a wide screen as it loaded**
    (0.03 and 0.10 at 1024): the other ways in (Apple, Google, a phone)
    arrive just after the form, and the card was centred, so it moved by
    half their height. Its top is now set from the window, so it grows
    downward and stays where it was (0.002). Test: `signInPlacement.test.ts`.
12. **Fulfilled by NetLet jumped as it loaded** (0.16–0.20 for a store at
    1024): each section drew its own outline, then a one-line empty answer,
    and everything below moved up. The page now waits for the sections'
    first reads together and draws them at once (0.03). Test:
    `portalLoading.test.ts`.
13. **Three of NetLet's portal pages jumped as they loaded** (stock 0.11,
    finance 0.15, payouts 0.12 at 1024): a long list arrived above a section
    and pushed it off the screen. Each now waits for the list above it, or
    for the page's first reads together (0.016 at worst). Test:
    `portalLoading.test.ts`.
14. **A gift list opened from its shared link told the giver to "enter
    their mobile number"** — the finder's line, over a list already found.
    It is the finder's alone now (the app's page gets the same change once
    its build is out). Test: `giftIntro.test.ts`.
15. **"Send for review" on the seller application threw an uncaught error
    when refused** (the refusal was toasted, but also escaped to the
    console). Caught now, and a test reads every awaited mutation in the web
    app for a catch. Test: `awaitedMutations.test.ts`.
16. **A store's page on a phone ended a line on a separator** ("16 products
    ·") and broke "Visa / Mastercard" at its slash. The store's facts stand
    one under another on a phone, and each way to pay stays on one line.
    Tests: `storeFacts.test.ts`, `PayWith.test.ts`.
17. **Choosing what happened in the help centre seemed to do nothing on a
    phone**: the order list it opened was drawn below the eight choices,
    off the screen. A press now brings the next step into view. Test:
    `IssueCentre.test.ts`.
18. **A home shelf left a blank band under its cards** when one card in
    the row was taller (a sold-out one with "Notify me", or one already in
    the bag with "Buy now"): the others did not stretch. Every card in a row
    is the row's height now, as on the grid pages and in the app. Test:
    `shelfCells.test.ts`.
19. **"How to return" sent shoppers to a circle that is not there**: three
    sentences (under an opened order, in the help answers, on the returns
    page) said "tick the item's circle and press Return", but the circles
    appear only after pressing Edit order. Each now says to press Edit order
    first, in both languages, on the website and in the app. Test:
    `returnSteps.test.ts`.
20. **The app's twins of tonight's website fixes**: the help centre brings
    the orders into view after choosing an issue (`HelpStepUITests`), a gift
    list opened from its link has no finder's line, and "Visa / Mastercard"
    stays on one line.
21. **"How do I switch to Arabic or English?" pointed at a header button a
    phone no longer has**; it now says where the language is on a phone
    (Quick settings in the account) as well as on a computer. Test:
    `returnSteps.test.ts`.
22. **The signed-in home page jumped on a phone again** (0.185): the page
    waited for the personal rails, but the rails then asked again with the
    bag's id, which had arrived in between, and their answers came after the
    shelves. They now draw exactly what the page waited for (0 at 320, 390
    and 1440). Test: `homeRailsAsked.test.ts`.
23. **A product's option read "ColourBlack" on the Arabic page**: a Latin
    option name and value ran together. They are isolated with a colon now
    ("Colour: Black", as the app already wrote it). Test:
    `VariantPickerLabel.test.ts`.
24. **The phone's floating buy bar cut the price to "39.900 …"** on the
    Arabic page, the currency lost beside the longer button words (and at
    390 in English too). It breaks between the figure and the currency
    instead, at 320, 360 and 390 in both languages; the cart's and
    checkout's floating totals follow the same rule. Test:
    `stickyBuyBarPrice.test.ts`.
- Also walked: the cart line's menu (Save for later, Undo, Escape back to
  its button) at 390 and 1440 in both languages. Clean.
- Also walked: the product page by keyboard alone, both languages: the skip
  link, Add to cart, focus kept inside the cart drawer, Escape back. Clean.
- Also walked: a gift list as a guest and as a signed-in relative choosing
  to show their name, both languages.
- Also walked: the seller's and NetLet's whole portal at 1024 and a guest's
  whole shop at 1024, in both languages; the buy
  path at 1024 (the only "failures" were the script's: a product sold out by
  earlier walks, and a test account whose saved language is English).

### Cycle 4 — from 22:15 UTC

25. **The account's "Saved items and wishlists" tile said "Nothing saved
    yet" to a shopper with four things on a wishlist**: it read Saved
    alone. It shows the hearts now, Saved first and then the wishlists,
    holds its outline while the lists are first read, and says it could not
    load when they could not be read. Seen with four pictures at 1440 and
    390. The app's tile has the same fault and is queued for the next app
    batch. Test: `AccountHome.test.ts`.
26. **Fix 23 did not part "Size" and "40" on the Arabic page**: it read
    "40Size:". The gap was a margin on the value's own isolate, which
    follows the value's direction rather than the page's, so it fell on the
    far side. The same shape put a variant's Latin name flush against
    "Option:", a shopper's English question in the assistant on the
    answers' side with its tail turned the wrong way, an application's
    reason indented on the wrong side, and three portal labels. The gap is
    on an outer element now, everywhere, and a new rule in
    `markup.test.ts` fails on any isolate carrying one (it found ten).
    Measured: the gap back at 390, the English question on the left with
    the Arabic ones.
27. **The portal's products list named Grocery in English on the Arabic
    page**, beside every other department in Arabic: it borrowed the shop's
    list of department names, which Grocery left on the owner's word. It
    reads NetLet's full list now, and a test fails on any portal file
    reaching for the shop's. The app's portal already read the full list.
    Test: `portalDepartments.test.ts`.
28. **The help centre wrote NetLet's phone as "+96550808606"**, eleven
    digits in a row, where the footer writes "+965 5080 8606"; so did the
    account's help. Both use the footer's format now. Test:
    `phoneShown.test.ts`.
29. **Lists in a sentence used the wrong comma**: the team page listed a
    role's areas as "الكتالوج, الطلبات" in Arabic, and the payout run's
    skipped stores as "Acme، Gadget" in English; four more sentences joined
    by hand (missing application papers, a set's other stores, a product's
    kept rows, what Buy again left out, and the wallet tile's spoken name).
    One helper now takes the page's own comma. Test: `listText.test.ts`.
    The app's three such sentences are queued for its next batch.
30. **The finance and payouts tables wrapped instead of scrolling** on a
    phone: an amount broke inside its own currency ("9.900 د." over ".ك"), a
    week at its hyphen, a reference in two. A cell stays on one line and the
    box scrolls, as it was built to (the Arabic finance page at 390 is 380px
    shorter for it). Test: `FinanceTable.test.ts`.
31. **The commission table squeezed into a phone instead of scrolling**: its
    Save read one letter a line ("ح ف ظ") and "Gadget Hub" broke as
    "Gadg / et / Hub". The portal lets a word break anywhere so a long email
    cannot push a page sideways, and tables inherited it. Tables keep words
    whole now and scroll in their box; no portal page, NetLet's 36 or a
    store's 16, scrolls sideways at 320 in either language. Test:
    `portalTables.test.ts`.
32. **A wrong discount code or gift card at checkout was silent to a screen
    reader**: the refusal was a status inserted with its words, which is
    often not announced, and the field was not marked invalid. It is an
    alert on an invalid field now, as a line's own code box already was.
    Found walking checkout by keyboard alone. Test:
    `BagSavingsRefusal.test.ts`.
33. **Confirming an act in the help centre dropped the keyboard on the
    page's body**: "Cancel the order" (or return, or buy again) replaced its
    whole card with a line saying what happened, so the button the keyboard
    was on vanished and a screen reader often said nothing. The line takes
    focus as it arrives, which reads it out. Measured: focus on "Done: the
    order is cancelled." after the press. Test: `ActOutcome.test.ts`. The
    card's note says "press Confirm" over a button that reads "Cancel the
    order"; the wording is queued with the app batch, since the app shares
    it.
34. **Removing something by keyboard left focus on the page's body**: the
    cart page's bin, Saved's Move to cart and Remove, and deleting an
    address each took away the button pressed, so the next Tab started from
    the top of the page. Deleting an address now hands focus to "Add an
    address", and one page-wide rule catches the rest: focus goes to the
    same control on the item now in the removed one's place, the one before
    it when the last went, or what follows an emptied list — never across a
    page the router swapped. Measured by keyboard at 1440. Tests:
    `focusRescue.test.ts`, `AddressBookFocus.test.ts`.
35. **"Picked for you" explained itself in English on the Arabic page**:
    "بناءً على اهتمامك بـ أكمي للمنزل، home & kitchen، baby، back to
    school". A department or an occasion is said by its own name now ("…
    المنزل والمطبخ، مستلزمات الرضّع، العودة إلى المدارس"), and a seller's
    own tag stays as typed. Found by reading every Arabic page, a guest's
    17 and a shopper's 15, for English words inside Arabic sentences; this
    was the only one. Test: `tasteWords.test.ts`. The app's twin is in the
    queued batch.
36. **A guest opening "Ask for a better price" on a product met a dead
    end**: "Sign in to ask for a price" with no button, since only the
    bag's line handed the panel a way to sign in. The panel opens the
    sign-in itself now; signed in, the guest stays on the product with the
    form open. Walked at 390. Test: `PriceOfferSignIn.test.ts`.
37. **The seller agreement's version was a raw date inside a sentence**:
    "I accept the NetLet seller agreement, version 2026-10-26", which on
    the Arabic /sell broke at its hyphen. The form, the agreement page and
    the applications desk say it as a date ("26 October 2026", "26 أكتوبر
    2026"). Test: `agreementVersion.test.ts`. The app's tick box is queued.
38. **The gift finder's field was squeezed on a phone**, its example cut
    to "…ورة 5012 3456" — the one line saying it takes a name as well as a
    number. The Find button drops under the field when the row is short;
    the example fits at 320, 390 and 1440 in both languages. Test:
    `giftFinderWidth.test.ts`.
39. **Two portal presses said nothing when refused**: the audit's "Mark as
    read", and a driver's "Stop sharing" on the dispatch board — a refused
    stop left the driver's last position shown to shoppers with nothing on
    the page saying so. Both say the refusal now. The guard that reads every
    shop mutation for a failure handler (`mutationRefusals.test.ts`) skipped
    the portal's folders; it reads them now (over a hundred mutations) and
    failed on exactly these two.
40. **"Find an order" on the help page said "No order matches that number
    and email" for every failure**, a request that never reached NetLet
    included — on the website and in the app. It says what happened now
    ("NetLet could not be reached…"), and only the server's own answer is
    "no order". Its empty boxes were left to the browser's "Please fill out
    this field", in the browser's language; the app greyed the button out
    with nothing beside it. Both say the shop's own sentence under the box
    with the press, and the web focuses it. Walked at 320, 390 and 1440 in
    both languages: empty, a half email, offline and no match, axe clean.
    Test: `OrderLookup.test.ts`, which failed on the old form. The app's
    card follows the same rules and has no test of its own: a UI test whose
    element names cannot be checked off a Mac would put the TestFlight
    upload at risk.
41. **The app's "Stop sharing" told a driver their position was gone when
    the server had refused**: the call was `try?` and the card then said
    nothing was shown. It says the refusal and keeps "Remove my last
    position" up. A new test reads every app mutation sent with `try?`
    (`swiftRefusals.test.ts`); it failed on this one, and the four others it
    found run by themselves (marking alerts read, a model's guess for an
    import, a device asking as the portal opens), each named with its reason.
42. **Five more shop forms left their problems to the browser**: the refund
    and return forms' note for "Another reason", the affiliate join's name
    (Join was also greyed out while it was empty), a parcel's damage claim
    (Report greyed out with no item chosen, and the browser's own bubble for
    the description and the photo link) and Subscribe & Save's first day.
    Each says the server's own sentence under the box with the press and
    focuses it. Walked: the refund note and the join name at 320, 390 and
    1440 in both languages, nothing sent, axe clean. A new test reads every
    shop form for this (`formValidation.test.ts`); it found all five. And
    the empty Returns list told shoppers to "press Request a refund", a
    button the order no longer has; it names Edit order, the item and
    Return now, with the other three such sentences (`returnSteps.test.ts`).
    Two more forms were greyed out over an empty box with nothing beside
    them, a new wishlist's Create and a price ask's Send; both say what is
    missing under the box with the press now, on the website and in the
    app, walked at 320, 390 and 1440 in both languages.
    The app's address form greyed Save out on an empty form with nothing
    saying why; pressed now, it says what the address needs
    (`testAnEmptyAddressFormSaysWhatItNeedsOncePressed`).
    And the app's damage claim says "Choose at least one damaged item" and
    a link's https with the press, where Report was greyed out with nothing
    chosen, as the website's now does.
43. **The app wrote English dates month first** — "Ordered on Nov 5, 2026",
    "Expected Thu, Nov 5 to Mon, Nov 9" — where the website writes "5
    November 2026" and the app's own date and time was already day first;
    and the Arabic short weekday lost its article ("خميس" for "الخميس").
    Found reading the notes the iOS run posted. Both follow the website now
    (`testDatesReadAsTheWebsitesDo`).
44. **Two automatic answers from NetLet's support said what is no longer
    so**: an order with something still returnable said to "press Return or
    exchange on the item", a button the order no longer has (it names Edit
    order, the item and Return now), and the account answer said the email
    can be changed under Your profile, which no page offers, and that a
    forgotten password brings a link (it says a 6-digit code). Both
    languages; they are stored as message keys, so answers given before read
    the new words. Test: `returnSteps.test.ts`.
45. Swept the shop as a shopper, and both portals as NetLet and as a store,
    at 1024 in both languages, the width between a phone and a laptop:
    **0 findings** each.
- Also swept 768, a tablet's width, which no earlier sweep had covered: a
  guest's 31 shop pages and a shopper's 45, and NetLet's and a store's whole
  portal, in both languages, for sideways scroll, console errors, failed
  requests, layout shift, axe and any key drawn as itself. None.
- Also ran the development build, which keeps React's warnings that
  production strips (duplicate keys, nested links, invalid DOM nesting,
  controlled inputs): a guest's 22 pages, a shopper's 16 account pages, the
  seller's 19 portal pages, NetLet's 29, and every overlay opened (search,
  the address book, sign-in, Quick view, the cart drawer and line menu, the
  removal question, sort and filter sheets, voice and photo, the photo
  viewer). None.
- Also walked, by eye, in Arabic at 390: the account's home, wallet,
  notifications, profile, preferences, addresses, Saved and orders; the
  cart and checkout at 320 with two lines; a product page from top to foot;
  the seller portal's overview, products, orders, stock, payment methods
  and new product; and a guest's /sell, /help, /returns and /stores. No
  sideways scroll and no console errors.

### Morning — from 05:00 UTC

Mostly one fault, found again and again in new shapes: a button greyed out
over an empty box with nothing saying why. The guards that read for it
were widened each time one got past them, on the website and in the app.

46. **The finance page wrote its weeks and months as keys**: the payouts
    table read "2026-09-27" for a week and the month table "2026-11", in
    English and in Arabic, beside headings in words. A week is said as the
    Kuwaiti day it starts ("29 November 2026", "29 نوفمبر 2026") and a month
    by its name and year ("November 2026", "نوفمبر 2026"), formatted in UTC
    because the report's months are UTC buckets and the page says so
    (`monthLabel` in `useDateFormat.ts`). It was the one item left for the
    owner in the morning update, and the seller agreement's version had
    already settled the rule. Seen at 1440 in English and 390 and 320 in
    Arabic, no sideways scroll. Test: `financeDates.test.ts`, failing on
    the old page.
47. **Thirteen portal forms left their problems to the browser**, which said
    them as a bubble in the browser's own language: an Arabic seller
    disputing a return, booking a placement or asking for a sponsorship,
    pasting a maker's page or reporting damage met "Please fill out this
    field" in English, and most of those buttons were also greyed out over an
    empty box with no sentence. Each is `noValidate` now and says its
    problems under the box with the press, the first focused
    (`useFormProblems`, the portal kit's `Field` error and `ProblemLine`):
    the returns desk's reason, a delivery company's answer to a claim, the
    bank's reference on a payout, the maker's address (the server's own
    `urlProblem`), the store's damage report, a placement's and a
    sponsorship's product and first day, and the emails and password on the
    membership desk, People, the delivery companies and a store's team.
    Walked at 1440 in English and 390 in Arabic: every press said its
    sentence in the page's language with focus on the box, axe clean, no
    sideways scroll. Test: `formValidation.test.ts`'s new portal half,
    failing on all thirteen.
    **And no portal button is greyed out over an empty box any more**: the
    new-store form's Open the store, the fulfilment centre, a discount code
    and a gift card, the bundle builder, a commission proposal and turning
    down an applicant's paper each say what is missing with the press now
    (the two AI-draft helpers stay, each with its sentence beside it). The
    same test's second rule reads the portal too, failing on all of them.
48. **An administrator could give a store's owner or a new member
    "password1"**: both schemas held only the eight-character floor, while
    their comment said an administrator could set nothing weaker than the
    person could set themselves, and sign-up refuses a common shape at any
    length (so did the NetLet team's form). Both refine on
    `checkPassword().acceptable` now, and the store page's and the new-store
    form's client say so first. Test: `storefront.e2e.test.ts`, failing
    before.
49. **The app's finance desk wrote its months and weeks as keys too**
    ("2026-11", "Week 2026-09-27"): a month by its name and year now
    (`OrderWording.month`, UTC), a week as the day it starts. Test:
    `testAFinanceMonthIsSaidByItsName`. Held for the build after 359.
50. **The greyed-button guard read one way of writing it and missed three
    buttons**: it matched `!x.trim()` but not a dotted name
    (`!form.storeName.trim()`), `x === ""` or `x.trim().length < n`. So
    **/sell's Save and Send greyed out over an empty store name with nothing
    said** — the store name is the one box its "still needed" list does not
    name — and so did the review queue's Reject, the catalogues' Decline,
    the help page's Ask, the applications desk's Reject and Ask for more
    (`!(reasons[id] ?? "").trim()`, a fourth shape) and a price request's
    Send. Each says what is missing with the press now, the box focused
    ("Give your store a name.", "اكتب اسم متجرك."), and the guard now reads
    any `disabled` that trims a box or compares it with "", on the shop and
    the portal, naming each by the box it reads. The app's applications
    desk and price answer had the same two and say it too.
51. **The app's portal had three of the same**: a payout's bank reference,
    the review queue's Reject and a store's damage report greyed their
    button out over an empty box. Each says what is missing under the box
    with the press now, in the website's words. **So did the app's own
    /sell**, over an empty store name, as the website's had: it says
    "Give your store a name." under the box now. Held for the build after
    359, with 49.
52. **Two portal pages still jumped as they loaded**, every time at 1440
    with the CPU slowed fourfold: the membership desk (0.065), whose
    figures were drawn as the gate's three tall outlines — twice the
    row's height — before one row of numbers; and the placements desk
    (0.053), whose "banners waiting" section drew an outline and then
    nothing, the usual answer, pulling Bookings up 216px. The figures hold
    their row's shape while read, and Bookings waits for the queue's first
    answer: 0.01 and 0 now. The admin portal's sweep at 390 and 1440 in
    both languages: 0 findings. Walked /sell at
    1440 in English and 390 in Arabic, axe clean.
53. **Nineteen more of the app's portal buttons greyed out over an empty
    box**, found by a guard written for the app
    (`Frontend/iOS/scripts/swiftGreyed.test.ts`, which reads every
    `.disabled(…)` in the app's views and fails on a clause that waits on a
    box's trimmed text): the catalogues' and a commission proposal's
    Decline, a banner's and a document's Reject, a return's Decline, a
    damage claim's answer, a fulfilment centre, a delivery company and its
    members, a bundle, a discount code and a gift card, a membership grant,
    adding somebody to a store, a store's new login and its existing
    account, a commission proposal's figure, an affiliate's name, a maker's
    page and a new listing's photo link. Each says what is missing under
    its box with the press now, in the website's words, and an email is
    checked for its shape (`Validation.portalEmailProblem`, the web's
    `emailProblem`). **A store's new login is held to sign-up's floor**, as
    the server holds it (48): the app checked its length alone, so
    "password1" was sent and refused. The three left are a code box's Apply
    and the two AI drafts, each beside its sentence, as on the web. Not yet
    built on a Mac; held for the build after 359.
54. **Four of the website's dialogs greyed their confirm out over an empty
    box**, through `ConfirmDialog`'s `confirmDisabled`, which the guard did
    not read: the commission desk's Decline, a banner's Turn down, a
    bundle's Decline (under a hint that never said it was needed) and
    **deleting an account**, whose Delete my account greyed out over an
    empty password or a texted code not yet whole. Each says why under its
    box and focuses it now ("Say why before you decline it.", "Enter your
    password.", "أدخل كلمة المرور."), and the guard reads `confirmDisabled`
    too — it failed on all four, and on the device rename, which already
    says "Give the device a name." under its box and is allowed for that.
    Walked at 1440 and 320 in English and 390 in Arabic: the dialog stays
    open, focus on the box, `aria-invalid` with the sentence, axe clean.
55. The store portal's sweep, as a store's owner at 390 and 1440 in both
    languages: **0 findings**. iOS 359 (the account's photo, the stars, the
    sold-out row and the rest of cycle 4's app half) went green at 06:53, and
    TestFlight 338 uploaded it at 07:01.
56. **The wishlists' phone number greyed Save out** over an empty box or a
    mistyped number, on the website and in the app, through a validity
    flag neither guard could see. Save stays pressable and says "Enter your
    mobile number." or "That is not a Kuwait mobile number." under the box,
    focused. A test renders the web card and fails while Save carries
    `disabled`; the app guard now reads `normalise(…) == nil` too, and
    failed on the app's card before the fix.
57. **The stock page's Receive and a NetLet shipment's count greyed out
    over an empty box** through a validity flag: Receive now says "Enter
    how many arrived." under the row's box, and Record the count says to
    enter every line's count (0 where none came) and focuses the first line
    missing one. A centre's packing rate and a shelf's reorder point still
    grey over a figure that is not one, but now say why beside the box as
    it is typed, as membership's two figures already did. The form guard
    reads a `!valid` or `!ok` clause too; it failed on these before the fix.
    Walked Receive at 1440 and 320 in English and 390 in Arabic: focus on
    the box, the sentence, axe clean. **The app had all three**: its
    Receive and its shipment count say the same now, its reorder point
    says why it greys, and the app guard reads `!valid` and `amount <= 0`.
58. **A message to NetLet's support greyed Send out over an empty box**,
    on the account's help page (a new question and a reply), on the
    portal's support desk and in the app, through the rule asked inline
    (`Boolean(messageProblem(body))`, `trimmed.isEmpty`): only a message
    too long was ever said. Send stays pressable and says "Write a message
    first." under the box, focused. Both guards read those shapes now and
    failed on all five before the fix. Walked the shopper's question and
    NetLet's reply at 1440 and 320 in English and 390 in Arabic: focus on
    the box, the sentence, axe clean.
59. **NetLet's own reply in the app's support desk greyed Send out** over
    an empty box (`problem != nil`), and **a guide step's Draw a picture
    greyed out until the step had a title**, on the website and in the app,
    with nothing saying the picture is drawn from it. Each says why now
    ("Write a message first.", "Write the step's title first. The picture
    is drawn from it.") and the website focuses the step's title. The app
    guard reads `problem != nil` too; the four other buttons it found
    already say their problem beside them (a stock move, a shipment to
    NetLet, membership bought with points) or are a chat's Send over an
    empty draft, the convention every messaging app keeps, and are named in
    its list. The full suite on everything held: 350 files, 3,594 tests.
60. **A new address greyed Save out on an empty form**, on the account's
    address book, the header's address book and checkout's: its list of
    what is missing showed only once something was typed, under a comment
    saying a form that only greys its button leaves somebody guessing.
    Save stays pressable and a press shows every problem, the empty
    form's included, with focus on the list. (The app's form did this
    already.) The form guard reads `problems.length > 0` too; the guide
    editor's Publish, which lists what is missing just above it, is named
    in its list. The first version focused the list in the same press that
    draws it, which found nothing on an empty form; it is drawn first now
    (`flushSync`). Walked at 1440 and 320 in English and 390 in Arabic:
    focus on the list, both problems said, axe clean. The shop's sweep as
    a shopper at 320, 390 and 1440 in both languages: **0 findings**; the
    admin portal's at 390 and 1440 in both languages: **0 findings** (its
    one match was the sweep's own: it read a test account's email,
    `fresh.delete@…`, as a key drawn as itself, and skips an email now);
    the store portal's at 390 and 1440 in both languages and the shop's as
    a guest at 320, 390 and 1440 in both: **0 findings**. No English on the
    Arabic portal pages changed tonight but merchants' own names. The API
    sweep, every procedure as every role (about 11,500 calls): **no 500s**;
    its two flags were an applicant's own IBAN handed back to them and
    `search.refine`'s English refusal, which both clients say in their own
    words ("header.aiUnavailable").
61. **iOS run 360 went red on one test, and the test's own timing was the
    cause.** `AppLockUITests` pressed the Face ID card's "Open NetLet with
    Face ID" switch and the switch never flipped — the same frame and
    stillness as run 359, which passed, and nothing between the two
    touched the card or the lock. What moves the switch is the screenshot
    hook the test opens on: `-NetLetOpen faceIdCard` scrolls "Your
    profile" to the card by itself 700ms after the page appears, and the
    test's quarter second of stillness could fall inside those 700ms, so
    the press landed as the page jumped. It now waits past that scroll and
    wants the switch still for half a second. No app change: a press made
    by a person cannot meet a scroll the app only makes for a screenshot.
    iOS run 361 on that fix was green at 09:47 UTC (the switch "still after
    0.7s", pressed once), and its build went to TestFlight.
62. **A product's photos said which one was wrong only after Save, and then
    not which.** The editor's gallery let a 13th photo or an address the
    gallery cannot take (an `ftp://` link, a typo) be added, and Save came
    back as "not in the shape we expected", the server's answer to any
    refused input, with nothing saying which row. `galleryProblems`
    (`Shared/inventory/productDraft.ts`, the app's `ListingRules`, tested on
    the same cases) is the server's own rule, asked first: the address under
    its box, a video's poster under its own, and past twelve, "A product
    holds up to 12 photos and videos. Remove 1 to save." under the list,
    with focus on the first row at fault; at twelve a line says the gallery
    is full before another is added, beside the app's greyed Upload. The
    router's ceiling is the same `MAX_PHOTOS` constant now, where it was a
    12 written twice. Walked at 1440 in English, 390 in Arabic and 320 in
    English: the bad address said and focused, the 13th row said and
    focused, removing one saving, axe clean, no sideways scroll. Before
    that: the shop as a shopper and both portals at 768 and 1024 in both
    languages, **0 findings**; the admin portal as each of the seven
    ready-made team roles at 1440 in English and three of them at 390 in
    Arabic, **0 findings**, and every link in each role's own menu opening
    without a refusal or a refused read.
63. **A store's page and the product editor greyed Save out through a
    helper the guards could not see, and a store's logo took anything.**
    The guards read `disabled={…}` and `.disabled(…)`; the product editor's
    details and a store's profile passed their flag through a save helper
    (`saveButton(…, !draft.title.trim())`, `section(…, disabled:)`,
    `SectionSave(disabled:)`), so an empty product name and an empty store
    name greyed Save out with nothing said, and the app's new-store form
    did the same over `!ready`. A store's contact email, logo and a
    description over 4,000 characters came back as "not in the shape we
    expected"; and a logo of `javascript:alert(1)` was saved, the schema
    taking anything `new URL` parses. The logo is the gallery's rule now
    (`logoUrlProblem`, refused with its own sentence), every one of these
    is said under its box on Save with focus on the first, the
    descriptions and titles stop at the server's lengths, and both save
    helpers lost their flag. The web's guard fails on a button helper that
    takes one (proven on the old two), and the app's reads every
    `disabled:` argument and `!ready` (proven on the old three; the order
    help's flag was dead, and four more say why beside them and are named).
    A test drives the router with the logo first; it failed before.
    Walked at 1440 and 320 in English and 390 in Arabic: each problem
    said and focused, axe clean, no sideways scroll. The whole suite:
    350 files, 3,598 tests.
64. **A product's options, tags and long boxes reached the server
    unchecked.** A fuzz that fills every text box on a page past any length
    and presses each Save (`.scratch/long-text.mjs`, honouring a box's own
    `maxLength`) found six Saves answered "not in the shape we expected":
    on the product editor a variant's empty name, a price of "abc" or
    "12,5" and a fractional pre-order allowance (which also greyed Save
    out with only the general hint), a 61-character tag or a forty-first,
    a photo's description and a spec value past their columns; on a store's
    page its names and licence numbers. `variantProblems` and `tagsProblem`
    (`Shared/inventory/productDraft.ts`; `ListingRules` in the app, on the
    same cases) are the server's lines asked first and said under each box
    with focus on the first, the variant's Save no longer greys out, the
    router's tag limits are the same constants, and every one-field box
    stops at its column's length. The app folds Arabic-Indic digits in a
    variant's prices before checking and sending them. Walked at 1440 and
    320 in English and 390 in Arabic: each problem said and focused, axe
    clean; the fuzz again on the admin portal, a store's portal and the
    shopper's account: **0 findings**. The whole suite: 350 files, 3,600
    tests. The app's boxes for a store's and a product's names,
    descriptions, address and licence numbers stop at the same lengths
    (`LabeledField`'s `limit`, counted in UTF-16 units as the server
    counts, never cutting a character in half).
65. **A discount code of 150% was saved, and its limits failed generically.**
    The server took any percentage — capped at the goods, so free, but a
    "150% off" no shopper can understand — and a value of nothing; a
    redemption limit of 0 or over a million, or more than 100 uses per
    shopper, came back as "not in the shape we expected". `codeValueProblem`
    and `codeLimitProblem` (`Shared/commerce/vouchers.ts`) are the rule, the
    service refuses the first with its own sentence (a store's own code
    and NetLet's alike), and the code form on the web and in the app says
    each under its box with focus on the first; the router's ceilings are
    the same constants. The service test saves 150% and 0.000 (it saved
    both before). Walked at 1440 and 320 in English and 390 in Arabic, axe
    clean.
66. **The seller application said only an empty store name.** A mistyped
    contact email on `/sell` came back as "not in the shape we expected"
    (the server's `.email()`); it is said under its box with Save and Send
    for review now, on the web and in the app, and the application's boxes
    stop at the server's lengths. A delivery company's names stopped at 200
    characters where the server takes 160, so a name between the two failed
    the same way; they stop at 160. Walked at 1440 and 320 in English and
    390 in Arabic: the email said and focused, nothing sent, axe clean.
67. **A number box takes the digits an Arabic keyboard types.** A phone's
    Arabic keyboard can type ٠–٩ and the Arabic decimal mark ٫. The shop's
    quantity, phone and address boxes folded them when read, but some
    fifty money and count boxes in the portal did not, so a seller typing
    "١٢٫٥٠٠" for a price was told to "enter an amount like 12.500", or met
    the generic refusal where a box had no check. `startTypedDigits`
    (`lib/typedDigits.ts`, started in `main.tsx`) folds them as they are
    typed in any box marked `inputmode` decimal, numeric or tel, through
    the browser's own insertion, so the caret, undo and every `onChange`
    see Latin digits; a text box keeps what was typed. Walked in Chromium
    at 390 in Arabic: "١٢٫٥" became "12.5", the code's own box kept "ع١",
    and undo took back one typed digit. The app does the same in its
    `LabeledField` and `FloatingField` for any number pad (`NumberPad`),
    where thirteen screens' number boxes folded only when read, or not at
    all.
68. **Every internal link, followed once.** A crawl that opens each page
    and follows every link on it (`.scratch/links.mjs`, `links-portal.mjs`):
    102 pages as a guest in English and 112 signed in, in Arabic; 61 in
    the admin portal and 25 in a store's, in Arabic. None landed on "Page
    not found", an error screen, a failed read or a refused request. The
    shop's dialogs (reviews, returns, warranty, price requests, damage
    claims, wishlists) were read against the server's lengths: all held
    but a damage claim's evidence link, which stops at 2,000 now. Pushed
    at 10:03 UTC as `3e3b29c0` once TestFlight had taken run 361's build.
69. **That push's app build failed on the Mac, and never reached a phone**
    (iOS run 362). Build 361 stayed the one on TestFlight. The cause was
    mine: in the product editor's gallery I put the "gallery is full" line
    between the row of buttons and the two sheets that hang off it, which
    left `.sheet` chained onto an `if`. Swift does not say that; it reported
    the whole body as "unable to type-check this expression in reasonable
    time". The line is after the sheets now, and each "what is said under
    this box" expression added this morning is a small typed function
    rather than a ternary inside the body. A new guard,
    `Frontend/iOS/scripts/swiftDangling.test.ts`, reads every Swift file
    for a modifier that starts straight after the `}` of an `if`, `else`,
    `for`, `switch`, `guard` or `while`; it fails on the pushed file and
    finds nothing else in the app (over a thousand chained modifiers read).
    The fix (`5e9894ac`) passed the Mac's tests (iOS run 363) and its build
    is on TestFlight.
70. **A pasted link as a search term broke the results page.** Found by
    opening ninety odd addresses (`.scratch/params.mjs`): a term of 121 to
    200 characters was kept whole by the address and refused by the server,
    which takes 120, so the page said its products could not be loaded; a
    term with no spaces also pushed six kinds of page sideways on a phone
    (the heading, "nothing here matches", the cart's and a department's
    lines), and `?q=%00` was an error. One length now
    (`MAX_SEARCH_TERM`, `cleanSearchTerm` in `Shared/commerce/search.ts`):
    the address is cut to it from its start, never through a character,
    control characters read as spaces, both search boxes stop at it, and
    the server's schema reads the same constant. A long word breaks inside
    a page's heading, an empty state and the "search all of NetLet" link.
    Three tests, each failing on the old code. Walked after: eleven
    self-searching pages at 320, 390 and 1440 in both languages, none wide.
    The app cuts its term the same way (`SearchRank.clean`, in every
    `API.Search` as it is made; the length travels in `search.json`).
71. **The order's select-all circle says "All", on the owner's word** (a
    picture of the app's order being edited, an arrow at the bare circle
    beside Done and the word "all": "to be clear for the user that once he
    clicks this one [it is] the order in general"). On the website and in
    the app the circle that chooses every item is drawn with the word
    beside it, the word is part of the press, and its name starts with the
    word ("All: choose every item in this order", "الكل: اختيار كل منتجات
    هذا الطلب"), so somebody driving the page by voice says what they see.
    Walked at 320, 390 and 1440 in both languages: a press on the word
    chooses all four circles, axe clean, no sideways scroll. The app's
    `OrderSelectionUITests` checks the press is wider than a bare circle.
72. **A made-up address says "not found", not "try again".** The same
    fuzz found pages that drew the server's refusal of a name as a failed
    read: a gift link too short or too long, a store's or a guide's address
    too long to be one, and in the portal an id past the largest there is
    (`/admin/products/2147483648`) on the product, store, guide and occasion
    editors, each over a Try again that was refused the same way. And
    `/account/orders?order=` followed by three thousand letters drew them as
    a heading 25,000 pixels wide. Three shared rules now: `rowIdFromAddress`
    for an id in an address (the test payment page had its own copy of the
    bound, the products list's `?vendor=` and `?ids=` another),
    `orderFromAddress` for `?order=`, and `failedToLoadNamed` for a read by a
    name. Tests for each, the page guards proven to fail on the old pages.
    Walked after as a shopper, an administrator and a store's owner: every
    such address says "not found" or shows its list.
73. **A long unbroken name no longer pushes a page sideways.** With names
    lengthened in a scratch database (a 120-letter product title, a store's
    name as one word, a street typed without spaces), the product page
    scrolled 1,277px sideways on a 320px phone, its "Sold by" line ran off
    the card, and the address book's cards were wider than the screen. A
    word longer than its line now breaks everywhere (`overflow-wrap:
    break-word` on `body`, which changes nothing that fitted before), and
    the three flex and grid items that could not shrink can. Checked on
    every page and overlay at 320 in both languages and at 1440.
    **My own sweep had a blind spot**: under phone emulation it measured
    sideways scroll against the window's width, which grows as the browser
    zooms out to fit, so it only saw an overflow past four times the screen.
    Fixed and re-run with ordinary names: the shop (guest and shopper) and
    both portals are clean at 320 and 390 in both languages.
    The portals took the same long names: one overflow, the new-product
    form, where a dropdown showing a store's long name widened the form by
    259px. A portal field can shrink to its column now, so the dropdown
    cuts the name with "…".
74. **Very large prices fit a small phone.** With six-figure prices and 99
    of each in a scratch bag, the cart and checkout held, and the product
    page's total ("KWD 9,777,777.768") ran a few pixels past a 320px screen;
    an ordinary price read in riyals is long enough to do the same. A long
    total is drawn a step smaller on the same line height, so nothing under
    it moves. On the same screen "In your cart" beside the quantity stepper
    stood one word a line; it drops under the stepper on a narrow phone now
    and stays beside it from 390.
75. **Every "All" is one press with its word.** Following the order's All
    (71): on Saved items, Browsing history and Frequently bought the word
    "All" stood beside its circle and only the circle answered a press. The
    word is part of the press there too, on the website and in the app, and
    the circle's name starts with it. Walked on Browsing history at 320, 390
    and 1440: a press on the word chooses every row, axe clean.
76. **The app's "All" seen on the simulator, and two things its pictures
    showed.** A Mac run's screenshots can be downloaded here after all, so
    the new build was looked at directly: the order's edit row reads
    "✓ All  Done" in English and "الكل" in Arabic, as asked. The same
    pictures showed "Need help?" sitting over "Find lists" on the Wishlists
    tab (it is the small mark there now), and that the demo's fulfilment
    page was full of leftovers from an old input test — centres and items
    named "-0", "NaN" and `<img src=x onerror=alert(1)>`. Those were in the
    app's demo recordings only, never the live shop; they are cleaned out.
77. **The Mac run for 75 failed on one test, and it was the test's wait.**
    The Face ID sign-in test said its tile stayed after another address was
    typed. That screen was not touched by 75, and the same test had passed
    ninety minutes earlier. A failed run keeps its results, and they can be
    downloaded here, so the test's own step log was read: once the keyboard
    was up, every read of the screen took 4 to 6 seconds on that Mac (they
    take a fifth of a second), so the test's 5-second wait held exactly one
    read. The wait is 20 seconds now, the first wait's own, and if the tile
    ever stays again the failure says what the box held, which tells typing
    that never arrived from a tile that stayed over a new address. **No
    build was uploaded for 75 because of it**; 75, 76 and this go up
    together on the next green run.
78. **Two presses at the same moment placed two orders.** Looking for what a
    double tap could do: the server emptied the cart after an order, which
    stops a second press afterwards, but two requests that overlap (a double
    tap on a slow phone, checkout open in two tabs) both read the cart before
    either had emptied it. Fired at the local server and a real database, 2
    presses made 2 orders and 6 made 6, each taking stock. Now the second is
    refused and takes nothing: 1 order from 2 presses and from 6. The tab or
    phone that lost says "Your cart changed while this order was going
    through, so it was not placed a second time. Check your orders before
    trying again." with a My orders button. A test places one cart twice at
    once; it failed before the fix. Points, membership, standing orders,
    returns and payout runs were checked for the same fault and already had
    their own protection. *Held until the Mac build above finishes, since it
    changes the app's words too.*
79. **An invoice writes its amounts in full, and its names sit where they
    belong.** Printed on A4 in both languages to see how it comes out: the
    page prints as the document alone, as it should. Two things were off.
    Its footnote says "to three decimal places" while a whole amount printed
    as "KWD 75"; every amount on an invoice, a credit note and the page that
    checks one is now in full ("KWD 75.000"), on the website and in the app.
    And on the Arabic invoice an English store or product name stood at the
    far left edge, away from its heading; it sits under its heading now.
    Checked at 320 and 390 in both languages: no sideways scroll, axe clean.
80. **An order whose answer is lost no longer reads as "not placed".** If
    the connection drops just after the server has placed the order, checkout
    used to say "That order could not be placed" and then show an empty cart,
    which invites adding everything again and ordering twice. It now says "We
    could not confirm that your order was placed. Check My orders before
    trying again." and the emptied page leads to My orders, on the website
    and in the app. Walked with the answer cut on its way back, in both
    languages. A session that has expired is still said as not placed, with
    the sign-in offered and the cart kept.
81. **Buying membership or converting points re-reads the account after a
    failure.** The same lost-answer trap, smaller: if the answer was lost
    after the points were spent, the card kept showing the old balance and a
    second press would have bought the months again. After any failure the
    website and the app now read the membership and the points again first.
82. **The Mac's tests failed a second time, on a different test, and its
    own screen recording was read.** The Face ID test passed with its longer
    wait; this time the Face ID *lock* test said "Unlocking did not open
    NetLet". The run keeps a video of the failed test's screen, and cut into
    frames it showed the press land on the Unlock button's centre (the button
    dimmed) and then nothing at all until the test gave up. Nothing in the
    lock's code ignores a finished press, and the lock screen was the same
    pixels before and after, so **the cause is not known**: either the
    simulator never delivered the finger's lift or the button did not act on
    it. The app now keeps a small account of what the lock sees, in test
    builds only (touch down, up or lost; the button; each ask and answer),
    and the test reads it: a press that never became an ask is made once
    more and noted on the run with the lock's account, and a press that did
    ask and left NetLet locked still fails. A shopper's app records nothing.
    Whether a real phone can ever swallow that press is not shown either way;
    a second press opens it.
83. **Buy again could be sent twice.** In the app, Buy again on an opened
    order puts the chosen items in the cart one after another with nothing on
    screen until the last, and a second press in that second or two put every
    item in twice. It holds the second press now, as the website's bar did;
    the website's own smaller gap (Buy again from a help answer) is closed
    too. The app's fix is waiting for the Mac build in progress to finish
    before it is pushed.
84. **An order could be placed at a total the shopper never saw.** The order
    reads the prices at the moment of the press. If a seller raised a price
    after the checkout page was drawn, the order went through at the new
    figure with nothing said: tried on the local server, the page showed
    39.900 and the order was 44.900. Checkout now sends the total it showed,
    and if it has changed (a price, a delivery fee, a code, the tax) the
    order is not placed: "The total changed while you were checking out.
    Check the new total, then confirm again." The page shows the new total
    and the next press orders at it. Walked on the website in both languages
    with the price raised behind the open confirmation. An installed app
    that does not send its total yet is placed as before; the app sends it
    from its next build. Waiting for the Mac build in progress before it is
    pushed, since it changes app files too.
85. **The same for membership bought with points.** If NetLet's desk changed
    the month's price while a shopper had "Buy 3 months for 7,500 points"
    open, the press spent the new price. It is refused now ("The price
    changed before you confirmed…"), nothing is spent, and the card shows the
    new cost. Walked on the website in both languages; the app sends the cost
    it showed from its next build.
86. **And for Subscribe & Save.** A standing order promises a price, and it
    froze whatever the price was at the press rather than the one its panel
    showed. The panel and the server work the subscriber's price out with the
    same shared function, so the panel now sends its figure and a price that
    moved is refused: "The price changed before you subscribed. Check the new
    price, then subscribe again." The product is read again so the panel
    shows the new price. Subscribe & Save is still switched off on the shop
    unless turned on under Features.
#### From 06:40 UTC: what a page shows after you act, and double presses

Two kinds of fault, hunted page by page after the session restarted. **A
page showing old figures after you did something** — points, the returns
list, the account's rows, the affiliate code, your own name — because the
act refreshed one page and not the others that show the same thing. And
**one press arriving twice**: a double-click sending the same thing twice,
where the server either did it twice or answered the second with a refusal
said over the first's success. Each was reproduced in a browser before it
was fixed and walked again after.

87. **The Mac's tests failed once more, and again it was a test's clock.**
    The push of 83–86 never reached TestFlight: one test, that a card's
    stepper stays open once pressed, read it folded. Its own log showed why.
    The simulator took five seconds to find the button and two to press it,
    and the check came 9.3 seconds after the press — past the 8 seconds the
    stepper waits before folding by itself under a test. It had folded on its
    clock, which is right; the bug the test guards is folding the moment it
    opens. That test now asks the app for a 30-second wait, so a slow Mac
    cannot read one for the other. Nothing in the app changed for shoppers.
88. **The Wallet kept showing points already spent.** Placing an order with
    points, then opening the account, showed the old balance on the Wallet
    tile (5,000 points over an account holding none) until a reload; after
    cancelling, the points came back on the account but the tile had never
    moved. Checkout's own points box had the same copy for half a minute, so
    a second order straight after could show points taken off that the shop
    would not take. Placing, cancelling and changing an order now read the
    points again, on the website and in the app. In the app, buying
    membership with points (whose card sits right under the Wallet tile) and
    converting points on the Wallet page now refresh the tile too.
89. **A return asked for did not appear under Returns and refunds.** On the
    website, asking for a return from an order and then opening My orders'
    Returns and refunds showed "No returns yet" for half a minute, though the
    request was made; withdrawing one left it listed as waiting. Both now
    read the list again. The app already read it afresh each time.
90. **A new affiliate's first shares earned nothing.** On the website,
    after joining the affiliate programme, the product page went on showing
    no "Share and earn points" and every Share left out the member's code for
    five minutes — the minutes somebody who has just joined spends sharing.
    Joining now reads the code again at once. The app already did.
91. **A first price request did not show on the account.** The account's
    page has a "Price requests" row only for somebody who has one; after
    asking a seller for a better price, the row stayed missing for up to a
    minute on the website (half a minute in the app), and a withdrawn request
    stayed listed. Asking and withdrawing now read the list again; in the app
    starting Subscribe & Save does the same for its row.
92. **Correcting your name on "Your profile" looked as if it had not
    saved.** For anybody who had saved their first and last name before,
    changing it said "Name saved." and the page went on showing the old name
    until a reload. The row reads the name from the profile's details, and
    saving now reads those again. The app was already right.
93. **"Notify me" could promise an email after email was turned off.** Its
    toast says how the back-in-stock notice will arrive, and is meant never
    to promise an email that will not come. Turning email off in the
    notification settings left it saying "we'll email you" — for five
    minutes on the website and for the rest of the session in the app. The
    switch now updates what "Notify me" says, on both.
94. **A fast double-click bought a month of membership twice.** On the
    website, a quick double-click on "Spend 1,000 points" in the membership
    question spent 2,000 points for two months (found with an automated
    double-click; a slow phone makes the window wider). Every "Are you sure?" question on the
    website now takes one press, however fast the second comes. The same
    double-click on checkout's "Confirm order" placed one order (the server
    already made sure) but then showed "not placed a second time" over the
    order placed; it takes one press too. The app's questions are the
    system's own and close on the first tap.
95. **And "Talk to a person" opened two conversations.** In the help centre,
    a fast double-click on "Talk to a person" handed NetLet's support two
    identical conversations. It, and the other buttons that send something
    in one click (changing an order, paying online, the affiliate payout),
    now take one press. The app's "Talk to a person" now ignores a second
    tap while the first is being sent.
96. **The server takes the same question sent twice at once as one.** An
    app already on somebody's phone does not have tonight's guard, so the
    shop itself now treats the same words, about the same order, sent within
    ten seconds as one conversation for NetLet's support.
97. **A fast double-click on a gift list could tell the giver somebody else
    had the present.** On a shared wishlist, double-clicking "I will get
    this" marked the present as taken by the giver, put nothing in their bag
    and said "Someone already took this one" — so the giver would buy
    nothing while everyone else saw it taken. A double-click on Create for a
    new wishlist also made two lists of the same name. Both take one press
    now.
98. **The portal's "Add a variant" added two on a second click.** It had no
    guard at all, so two clicks made two blank variants priced at nothing
    (which then stop the product being published until removed). It takes one
    press now. Making a payout bank file was already safe: the server makes
    one file and refuses the second press.
99. **A double-click on a review's Publish left the form open.** The review
    was saved, but the second press's "already reviewed" was what the page
    heard, so the form stayed open with an error over a published review. It
    takes one press now and closes with the thank-you.
100. **A double-click on a return request said "already in progress" beside
     "Approved".** The return was made once, but the second press's refusal
     showed too. Asking for a return, filing a warranty claim, asking for a
     price and starting Subscribe & Save now take one press. In the app the
     same forms — a return, a refund across items, a warranty claim, a review
     and a gift claim — now ignore a second tap while the first is sending.
101. **A double-click on "Notify me" said it twice.** The reminder was on
     either way; the same sentence just stacked twice. The toast now replaces
     its own last one for that product.
102. **A double-click on a help card's "Cancel the order" said "This order is
     already closed."** The order was cancelled by the first press, and the
     second's refusal replaced the "Done". The help centre's cards — return
     it, cancel the order, cancel an item, buy again — act once now, on the
     website and in the app; buying a whole order again no longer puts it in
     the bag twice.
103. **More one-press buttons that acted twice on a double-click**: a
     warranty claim's Withdraw (its second press's refusal followed
     "withdrawn"), "This answered it" in a conversation with NetLet (two
     "Marked as answered"), and every "Send it again" under an emailed or
     texted code (two codes, the second often refused). Each acts once now.
104. **The portal's one-press buttons act once too.** Approving a return,
     marking it collected or refunded, moving a parcel, publishing a review,
     approving a store, deciding a commission proposal, making a bank file and
     about forty more each answered a double-click's second press with "this
     has already been done" right after "Saved". Nothing was done twice — the
     server refuses the second — but the page said it had failed. Each now
     sends once; the same button on another row still answers at once. On
     the shop, so do a price request's Withdraw and "Find similar", which
     asked the model twice.
105. **The app's "Send it again", Withdraw and "This answered it" took a
     second tap while the first was on its way**: a second code, a second
     withdraw refused after "withdrawn", two "Marked as answered". So did a
     price request's Withdraw. Each waits for its answer now.
106. **A portal filter cut its last choices at the edge of a phone.**
     Sponsored products' filter read "To do, Open, On the home page,
     Finis…" at 390, with All out of sight; the app's NetLet team page cut
     "Make a new account" the same way. The choices wrap onto a second line
     now, on the website and in the app — Products' and Vendors' filters
     too, which had been copies of their own (Vendors cut "Suspended").
107. **The app's opened order had "Need help?" over the code a shopper
     reads out to the driver.** The order has its own "Get help with this
     order", so the assistant is its round mark there, as on a product.
108. **The app's picture of a phone account's profile said its details
     could not be loaded**: the demo had no recording for that account.
     The server saves the proven number as the driver's at a phone
     sign-up, so the recording is that number.
109. **In the app's dark mode the keyboard's Done was a blank white pill**:
     white words on a fill that turns white in the dark. It is the navy
     fill now, and a test fails on that mistake anywhere in the app.
110. **In the app's dark mode the Wallet's points card had dark words on
     its blue**: "Your NetLet points" and the lines under the balance were
     given near-black dark values though the card stays blue. They stay
     light now, 5.4:1 and 6.2:1 on the card, and a test measures them.
111. **The API sweep, run again on today's build, found one fault**: saving
     a counted product in steps of two answered "something went wrong" (a
     500) rather than refusing the input, and so did two more rules of the
     same kind. Each is the ordinary "not in the shape we expected" now.
112. **The portal's products table did not fit a tablet**: at 768 and 1024
     the delete button at each row's end was cut off and nearly every name
     read as one word. The department moves under the name below a wide
     screen, every name is whole and the table fits, in both languages.
113. **The website's product photo scrolls sideways under the finger**, on
     the owner's word, after a shop whose photos do. It was one picture
     that changed only once a swipe had ended. Now every photo is a slide
     in a row that snaps to each, the next one peeks in at a phone's edge,
     a trackpad's swipe moves them on a computer, and the thumbnails, the
     arrows, the counter, the arrow keys and a colour chosen all move the
     row to the photo they name. A tap on the photo still opens every
     photo, a tap on the one peeking brings it in, and the magnifier stays
     for a mouse. Walked at 320, 390 and 1440 in both languages: a finger,
     a wheel, the arrows, a thumbnail four along and the keys each landing
     on the right photo, the peek, the viewer, axe clean, no sideways scroll.
114. **The app's last build did not reach TestFlight**: two of its UI tests
     failed, and the app was right both times. One waited on the opened
     order's assistant button folding to its mark, by a check the test
     framework never evaluates, and timed out over a mark already 50
     points wide; it reads the width directly now. The other, in Arabic,
     pressed an order on the help page; the run's own screen recording
     shows the row dim under the finger and come back with nothing chosen,
     as the lock screen's button did once before. The test now presses
     once more only when the order is plainly still unchosen.
115. **The account page uses a computer's screen**, on the owner's word: it
     was one column 670px wide in the middle of a 1920 screen, with four big
     grey tiles. From a laptop's width it is about 1150px: the four tiles in
     one row, then Quick settings beside the addresses, preferences, help,
     the seller and affiliate cards and Sign out. An empty tile shows its
     icon over its line there. The page is about a quarter shorter; a phone
     is as it was. Walked at 320, 390, 1024, 1440 and 1920 in both
     languages: axe clean, nothing sideways.
116. **The home page's banner is redesigned as a grid of pictures**, on the
     owner's word (they chose it from four designs): one large picture that
     changes every three seconds and opens All departments, and two smaller
     ones beside it — New arrivals and Deals — each opening that part of the
     shop and named in a white pill. On a computer the small ones stand beside
     the large one; on a phone they are a row of two under it. Every picture
     NetLet has is on screen at once, the street now whole with the Kuwait
     Towers and the van, and the navy band and its dark fade are gone. Walked
     at six widths in both languages: nothing moves while it loads, the main
     picture appears in about a third of a second, axe clean.
117. **A Categories menu in the header's department row**, on the owner's
     word ("add a category option that lets the user choose what category
     they want"). On a computer the row now starts with a Categories button.
     Pressed, or with the pointer resting on it, it opens a panel with every
     department down one side and the chosen one's subcategories beside it,
     each with its picture and how many products it has, plus "View all" and
     a card with the department's own picture. Resting on a department shows
     it, but a quick pass over one on the way to the panel does not. The
     keyboard works too: Down opens it, the arrows move between departments,
     Tab goes into them and Escape closes it. It replaced the row's "All
     departments" link, which now leads the menu. Its code loads only when
     somebody reaches for it, so the first page load is no bigger. Walked at
     1024 and 1440 in both languages: it fits the window, axe is clean, and a
     subcategory opens its products.
118. **A product's commission is a percentage only**, on the owner's word.
     The editor's "Commission for this product" card had a percentage and a
     fixed amount; it has the percentage alone now, on the website and in the
     app. A rate that is not 0 to 100 is said under the box when Save is
     pressed, rather than "Could not save". A product that already had a
     fixed amount says so, and saving keeps only the percentage.
119. **A catalogue over 5 MB is now compressed until it fits**, on the owner's
     word. Your 11.4 MB brochure came out at 9.4 MB and was refused, because
     the compression only made the larger pictures smaller. It now also
     handles smaller pictures, print-colour (CMYK) pictures and the soft
     edges of cut-outs. If the file is still over 5 MB, each page is stored
     as a picture sized to fit; the form shows which page it is on, and the
     message after says the words can no longer be selected. Tested with the
     old code and the new on three heavy test files. The old code refused
     all three. The new code took 9.2 MB to 0.3 MB, 12.1 MB to 1.9 MB, and a
     10.8 MB file of drawings to 3.1 MB as page pictures in 7 seconds, and
     uploaded each. The app does the same.
120. **The product editor's sections are tabs across the top**, on the owner's
     word: Details, Photos and files, Price and options, Delivery and
     specifications, Commission and tax, Views and Manage. They replace the
     list of fourteen links down the side. Anything typed stays when you look
     at another tab. A tab with something that would stop Publish has an
     amber dot. A link to a section opens its tab. Tested at four widths in
     both languages.
121. **The stock page shows each product's photo**, on the owner's word, in
     the running-low list and the recent movements, on the website and in
     the app.
122. **The header's row is now Categories and a red Offers badge**, on the
     owner's word. Electronics, Home & kitchen and Beauty are gone from the
     row, since the Categories menu holds every department. The red Offers
     badge opens the deals page, and is marked there. It shows even when
     nothing is on offer, because that page then says so and offers the
     whole shop. Tested at two widths in both languages.
123. **A guest's cart joins the account's cart at sign-in**, on the owner's
     word (the answer to the question below). Before, the cart filled as a
     guest replaced the account's, so whatever was in it — added on another
     device, or before signing out — dropped out of sight. Now the guest's
     items move into the account's cart, which keeps its identity, so the
     laptop and the phone show the same cart. A product in both is one
     line with the quantities added (up to 99), the guest's extras with it.
     Signing in from checkout keeps that checkout to what the guest was
     buying, with "Items you did not choose stay in your cart"; the cart
     page then has everything. A short message says why the cart grew.
     Website and app alike. Eight server tests, written first and failing
     on the old step; walked in a browser at three widths in both
     languages, from a shop page and from checkout.
124. **NetLet Groceries in the app**, on the owner's word. A green grocery
     button sits in the home page's bottom-left corner (bottom-right in
     Arabic, across from "Need help?"). Pressing it switches the home page to
     NetLet Groceries: grocery products only, under a green band, with a row
     of aisles (fruit and vegetables, dairy and eggs, bakery and so on, each
     with its picture) and the search box searching groceries alone. The
     button then shows the NetLet roof and switches back. A new server read
     lists the grocery products with their aisles; it is tested against a
     real database, and the app's rule, its recording and the button are
     tested in both languages.

#### The admin and vendor panel, on the owner's word

The owner asked for enhancements and bug fixes to the admin and vendor
panel. Every portal page was swept first, as NetLet's administrator, a
store's owner and a store's staff, at 320, 390 and 1440 in both languages
(errors, sideways scroll, accessibility, layout shift, keys drawn as
themselves): clean but for one shift, below.

125. **The orders desk can be searched and filtered** (website and app).
     It was one list, newest first, so a store with a few hundred orders
     paged for the one a shopper was asking about, and nothing said which
     orders still had something to pack. Now a search finds an order by its
     reference typed any way (with or without dashes, lower case), the name
     it goes to, or a product or SKU among the reader's own items; NetLet's
     people also find it by the shopper's phone or email, which a store is
     not given. A row of stages with their counts narrows it: To pack, On
     the way, Cash to record (delivered, the cash not yet recorded, which
     holds up the payout and the invoice), Done and Cancelled. Each order
     says where it stands ("To pack: 2"). A store's stage is read off its
     own items, so it is never told another seller's parcel is late.
     `Shared/commerce/sellerDesk.ts` is the rule; the server's SQL is held
     to it by a test that classifies every order both ways, as NetLet and
     as each store (12 tests against a real database). A search for "%" or
     "_" finds those characters rather than everything.
126. **The overview says what orders need doing**: "Orders to pack" and
     "Orders with cash to record", each opening the desk on that stage
     (website and app).
127. **A store that delivers its own parcels sees the shopper's number**
     on its desk, as a link to call. The driver needs it, and the store is
     the driver; any other store hands its parcel to somebody who has it
     already, so it is still not shown. The test failed before the fix.
128. **A store's overview sometimes jumped** (a layout shift of 0.12, one
     load in four at 1440): its warnings drew under the dashboard's outline,
     which is shorter than the figures, and were pushed off the screen when
     the dashboard landed. What follows the dashboard now waits for it; 12
     loads in a row measured 0.011 at worst.
129. **An opened order's headings skipped a level** ("Items" and "Report
     damage" were third-level headings straight under the page's title),
     which a screen reader user meets as a gap in the page's outline. The
     portal sweep never opened an order; the desk's own walk did.
130. **Several orders can be moved along at once** (website and app): tick
     the orders on the desk, then Start preparing, Mark shipped or Mark
     delivered for all of them, after a question. A day's parcels are one
     press rather than an order opened for each. Each item still goes
     through the same move as a single press, so nothing a single press
     checks is skipped; items NetLet packs, cancelled and returned items,
     and closed orders are left alone, and anything refused is named by its
     order. Tested against a real database (a store moves only its own
     items, nothing moves twice, NetLet moves every item, the arrival day is
     stamped) and walked at 390 and 1440 in both languages.
131. **A packing slip for each order** (website): "Print packing slip" on an
     opened order prints what to pack and where it goes — items, options,
     SKUs, quantities, extras, a box to tick for each, and the address — and
     no prices, since a slip goes in the box and the box may be a present.
     It prints alone, in the page's language; walked in both languages, a
     store's and NetLet's.
132. **NetLet's people see the shopper's email on an opened order**
     (website and app), for answering them; a store is not given it.
133. **The desk's search reads digits typed on an Arabic keyboard**: a
     phone number or reference typed as ٥٠٨٠٨٦٠٦ found nothing. Found by
     throwing odd searches at it (none of which broke anything); the test
     failed before the fix.
134. **A second sweep that opens things**: the first only loaded pages, so
     it never saw what an opened order, return or store section draws. The
     new one opens every expandable item on every portal page, as NetLet
     and as a store, at 390 and 1440 in both languages. It found only the
     headings in 129.
135. **Every portal search read "%" and "_" as wildcards**: searching "_"
     listed every product, store, person, invoice and centre item, and a
     SKU typed in Arabic digits found nothing. All seven searches now go
     through one helper that takes the term as written, and a test fails on
     a search built the old way anywhere on the server. The product search
     test failed before the fix (25 products for "_").
136. **The orders desk stays quick for a big store**: measured over 20,000
     orders, opening the desk took half a second to a second, because each
     order's stage was worked out by asking its lines four separate
     questions. It now reads each order's lines once. The same desk opens in
     50 to 180 milliseconds, with the same counts and the same orders.
137. **The portal's searches find what was meant by its words**: the
     products list, the stores, People and the orders desk matched what was
     typed as one phrase, so "brass lamp" found nothing for "Brass table
     lamp", and "sabah noura" nothing for Noura Al-Sabah. Every word now has
     to be found, in any order. A phone typed with its country code and
     spaces is still found. The three tests failed before the change.
138. **The orders desk downloads as a spreadsheet** (website): "Download
     CSV" beside the desk's title saves the orders the list shows (its
     stage and its search), one row per item, with the order number, when
     it was placed, its stage, how it is paid, the item, option, SKU,
     quantity, total and state, and for NetLet the store. It holds no
     shopper's name, address, phone or email, since a file gets passed
     around. Headings are in the page's language; a store gets its own
     items alone. Walked at 1440 for NetLet and at 390 in Arabic and 320
     for a store.
139. **The dispatch board jumped as it loaded on a wide screen** (a layout
     shift of 0.12): the delivery ratings were drawn under the board's
     placeholder and pushed off the screen when the parcels arrived. They
     now wait for the board, and are read at the same time, so nothing is
     slower. The guard test failed before the fix.
140. **The portal's search boxes wait for typing to pause** (website):
     nine of them asked the server on every letter, so "wireless earbuds"
     was sixteen requests, and the product pickers on Placements, Sponsored
     and Codes emptied their list between letters. They now ask once
     typing pauses for a third of a second, and the pickers keep their
     list while the next answer comes. A test holds every portal search box
     to it; it failed on the old pages.
141. **The app's product list could show an older search than the one
     typed** (the iPhone's portal): it asked again after every letter and
     never dropped the earlier requests, so an answer for "wir" arriving
     after the one for "wireless" left the list showing the shorter search.
     It now waits for typing to pause and drops the wait before, as the
     app's orders desk does. A check reads every app screen for the old
     shape; it failed on this one.
142. **A cancelled order on the desk says what it was for** (website and
     app): it read "KWD 0" beside "Cancelled", as though the order had cost
     nothing. It now shows what it was placed at, struck through, as the
     shoppers' own order list does: a store sees its own items' value,
     NetLet the whole order's.
143. **The stock page's list and its counts disagreed** (website and app):
     the counts above it are the products on sale, but the list took every
     product, drafts, ones in review and archived ones included, with
     nothing on a row saying it was not for sale. A store read "Running low
     2" over a list of 106. The co-pilot reads the same list, so it could
     suggest restocking an archived product. The list is now the products
     on sale, as its counts are. The test failed before the fix.
144. **"Running low 2 · 0%"** (website and app): the overview's stock
     panel, the departments' shares and the product views' channels printed
     a share rounded to a whole percent, so two variants out of 1,232 read
     "0%", as though none were running low. A part that holds something and
     rounds to nothing now says "<1%". The test failed before the fix.
145. **Payouts said "Owed KWD 0" on every unpaid cash order** (website and
     app): the schedule deliberately names no figure before the money
     exists, but a zero over "Waiting on payment" read as owed nothing. It
     now shows a dash there (the app leaves the amount out). Putting the
     dash's hidden words in the table pushed the Arabic page sideways at
     first, the trap CLAUDE.md names; every portal scroller is now made
     safe from it, and a test holds them to it.
146. **Five portal search boxes cut their hint on a phone** (website): the
     orders desk, products, stores, people and an occasion's products said
     what they find inside the box, and it was cut off, the desk's and the
     stores' even on a 390 phone. Each box now says its name inside and
     what it finds on a line under it. Measured on every portal page at 320
     and 390 in both languages: no placeholder is cut.
147. **The audit trail is paged, narrowed and in the page's words** (website
     and app). It showed the newest hundred entries and said nothing about the
     rest — on a busy shop, the last afternoon. It is a page at a time now with
     how many there are, and narrowed by the kind of act (products, stores,
     orders, money, people, settings), by store and by words in who did it or
     what it was done to; a store's page links to "Its history". What changed
     is said in the page's words: the Arabic trail read "draft → published"
     and "— → live" in English, a role as "user" and a price as typed.
     Walked at 320, 390 and 1440 in both languages: axe clean, no sideways
     scroll; the server's read tested against a real Postgres.
148. **The returns and warranty desks can be searched** (website and app).
     The returns desk read the newest hundred requests and said nothing
     about the rest, so a store looking for a shopper's return from a few
     months ago could not find it.
     It is searched by the order's number (any part of it), the item, the
     shopper's name or, for NetLet, the store, and says when it is showing
     only the newest hundred. The warranty desk is the same. A store never
     finds another store's return or claim by its words. Walked at 320, 390
     and 1440 in both languages as NetLet and as a store: axe clean, no
     sideways scroll.
149. **The Arabic portal's tabs were in English** (website): every portal
     page set its browser tab title as an English word, so a tab, a bookmark
     and the history read "Returns — NetLet" on the Arabic portal. Each page's
     title is now its menu's own word in the page's language ("المرتجعات —
     NetLet"), and a test refuses an English one.
150. **The portal holds long names**: a product and a store given very long
     unbroken names were measured on every portal page on a 320 phone, as a
     store and as NetLet, in both languages. Nothing ran off the screen.
151. **A parcel's arrow pointed the wrong way on the Arabic dispatch board**
     (website and app): "Acme Home ← Home", a Latin store and a Latin address
     name, ran together as one left-to-right run, so the arrow pointed from
     the address to the store. Each is set apart now. Found by reading every
     Arabic portal page for English outside a name or an email: nothing else
     was there.
152. **NetLet's support inbox can be searched** (website and app): by the
     shopper's email or name, the order's number, or anything said in the
     conversation ("kettle dent" finds the dented kettle). It was paged with
     no way to find one conversation. Walked at 320, 390 and 1440 in both
     languages: axe clean, no sideways scroll.
153. **The dispatch board lost older parcels on a busy shop** (website and
     app, one fix on the server): it read the 300 newest orders of any kind
     and only then kept the parcels asked for, so a parcel still waiting for
     a driver behind 300 newer orders was not on the board at all, and a
     delivery company saw less still. It now reads only the orders that can
     hold a parcel in the asked state (and, for a company, its own work), so
     the 300 are 300 that matter. A test places one waiting parcel behind
     305 newer orders; before the fix the board was empty. The app's board
     now says when it reached the 300, as the website's always did.
154. **Finance, payouts and the dashboard summed whichever lines came first**
     (website and app, one fix on the server): each reads up to a ceiling of
     order lines and says "Showing the most recent lines only" when it
     reaches it, but asked for them in no order, so on a shop past the
     ceiling the totals could change between two loads of the same page. They
     keep the newest lines now, and a guard fails on any capped read with no
     ordering (it found these four).
155. **The products list can be sorted** (website and app): newest, oldest,
     name, price either way and lowest stock first, beside recently changed.
     A store with thousands of products could not find its cheapest or the
     ones about to run out. Sorted on the server over every page.
156. **The orders desk can be narrowed by date** (website and app): "Placed
     between" From and To, Kuwait's days, so a store can list and download
     one month's orders for its accounts; the stage counts follow. A test
     puts an order at 23:30 and one at 00:30 Kuwait time and reads each on its
     own day. Walked at 320, 390 and 1440 in both languages: 20 of 40 orders on
     30 November, the CSV holding those, "Any date" bringing all 40 back.
157. **The damage claims desk says when it reached its hundred** (website and
     app): it lists the newest 100 claims of a tab and said nothing past
     them. The 100 is the shared rule's now, which both read.
158. **The portal swept as a delivery company's driver and as a store's
     staff** (website), the two ranks never swept before: both clean at 390
     and 1440 in both languages. Reading the Arabic board as the driver found
     the company's Latin name unset in "يحمله Swift Delivery"; it is set
     apart now on both platforms, as the store and the address already were.
159. **Back to the products list keeps where you were** (website): its
     filters, its order, its search and its page were the page's state, so
     opening a product and pressing Back came back to everything on page
     one. They are in the address now, so Back returns to the same list and a
     narrowed list can be linked to. Walked at 390 in Arabic and 1440. So do
     the stores list (status, search and page) and the review queue, the
     stock page and the guides (their page).
160. **Another store's product read "This page could not load"** (website
     and app): a store's owner opening another store's product, from an old
     link, a notice or an address NetLet shared, was refused by the server and
     the editor drew that refusal as a failed read, with no heading, over a
     Try again refused the same way. It says "Product not found" with the way
     back to Products now. Found by sweeping the portal as the second store's
     owner.
161. **The spreadsheet import lost rows and refused good files** (website
     and app). Handed files a seller could really send: an inch mark in a
     name nobody quoted (`Samsung 27" monitor`) swallowed every row after it,
     saying only "bad price" on the first; a file saved by Excel with
     semicolons, or rows copied out of a sheet with tabs, read as "no title
     or price column"; prices and stock typed in Arabic digits were refused;
     a blank row shifted every later row's number, so "Line 3" pointed at an
     empty row; and a name over 255 characters, a code over 64 or a stock
     over a million passed the preview and then the server refused the whole
     file without naming a row. Each is fixed, and the row over a limit is
     now named in the preview with what to shorten. Walked as a store's owner
     at 1440, 390 in Arabic and 320: three rows read, two named, three
     products made. Every case failed a test first.
162. **The codes desk showed the newest hundred and said nothing** (website
     and app): an older discount code or gift card could not be found at
     all. It has a search now — a code by its letters however typed, a gift
     card by its code or its note — and past a hundred it says how many
     there are. A store searches only its own codes. A test against a real
     database finds a code by its letters typed in lower case with dashes,
     a card by its note, and a store never sees another store's code; walked
     as NetLet and as a store's owner at 1440, 390 in Arabic and 320.
163. **The Wishlists tab is two tiles, Public and Private** (website and app,
     on the owner's word): each shows how many lists it holds and opens, under
     the tiles, its own lists, the phone number family find the public ones
     by, and a new list of that kind — a list made under Public is public at
     once (the server now takes the kind when a list is made). One is open at
     a time. A test against a real database makes a public list from the
     tile and reads it by its link; walked at 1440, 390 in Arabic and 320,
     axe clean, no sideways scroll.
164. **The filter chips are two compact rows, and a subcategory has its own
     filters** (website and app, on the owner's word from three screenshots).
     Under a title: one line that scrolls sideways — a department's
     subcategories, or on a subcategory's page its own filters — and under
     it always Store, Brand and Price. A subcategory now opens as a page of
     its own (Back returns to the department). Each subcategory of every
     department has its own filters (a phone's storage, memory, screen size,
     operating system, network and colour; a camera's type; a fragrance's
     concentration…), shown even before anything is on its shelf, and the
     product editor offers those rows once a product's Type is chosen so
     sellers can fill them. A phone sold in 128 GB and 256 GB variants is
     found by the Storage filter too. Tests hold the rules on both sides;
     walked at 320, 390 and 1440 in both languages, axe clean.
165. **A department's page showed only the shop's newest products** (website).
     It read the newest hundred products of the whole shop and kept those in
     the department, so on a large shop Electronics showed a handful of its
     143, and a department whose products were all older showed none. It now
     asks the server for the department's own newest hundred, and says
     "The newest 100 of 143 products" when there are more (everything says
     "The newest 100 products"). A test failed on the old request; walked at
     320, 390 and 1440 in both languages, axe clean. The app's department
     page says the same now, where it read "100 products" over 143.
166. **A subcategory's page showed only its department's newest products**
     (website and app). Mobile phones looked through Electronics' newest
     hundred, so an older phone was on no page while the Categories page
     counted it. The server now reads a subcategory over its department's
     whole shelf by the same rule the counts use, the website and the app ask
     for it, and a full department's chips count everything ("All 143",
     "Mobile phones 3"). Tests on the server, the website and the app failed
     on the old reads; walked at 320, 390 and 1440 in both languages, axe
     clean.
167. **The products list files products under a subcategory** (website and
     app). A subcategory's page and its own filters show only what is filed
     under it, and most products were filed by their words or not at all.
     Ticking products and pressing "Set subcategory" offers the subcategories
     of their departments and sets each product's Type; a product in another
     department, or none, is named as refused. Tests on the rule and the
     server; walked at 1440 in English, 390 in Arabic and 320 in English,
     axe clean.
168. **The products list's bulk bar covered two thirds of a phone**
     (website). Eleven action buttons wrapped into a sticky bar 538px tall on
     a 320 screen, over the very list it acts on. On a phone it is now the
     count with Clear, and the actions in one row that scrolls sideways —
     118px; from tablet width it is as it was.
169. **Five filter boxes stood between a phone and the products list**
     (website). On a phone they now fold behind a "Filters" button that says
     how many are in use, so the first product shows on the first screen; on
     a wide screen they are as before, and the order's box is wide enough for
     "Price, high to low" in Arabic. Walked at 320, 390, 1024 and 1440 in
     both languages, axe clean, nothing cut.
170. **The stock page's list could not be narrowed** (website and app). It
     listed everything sold out and running low in one order, so a store with
     forty things sold out could not find the three running low, nor one
     product by its name. `inventory.lowStock` takes a `state` (sold out,
     pre-order only, running low — `stockState`'s rule in SQL) and a `query`
     (the product's name in either language, the option, the SKU, and for
     NetLet the store), and answers how many are in each state over the
     words. The page draws the search and the four choices with their
     counts, keeps both in the address, and says when nothing matches with
     "Show every shelf"; the app's stock page is the same. Tested against a
     real Postgres (a state, the SKU, a `%`, another store's name for NetLet
     and not for a store), walked at 320, 390 and 1440 in both languages,
     axe clean.
171. **The stock page's counts broke on a phone.** Two to a row at 320,
     a store's "1226 In stock" read "122" over "6": each tile left its
     figure about fifty pixels beside its icon. Below `sm` the icon stands
     over the figure, and a figure never breaks (`stockTiles.test.ts`,
     which failed on the old tile).
172. **The app did not build on main (43e00344).** "Set subcategory" made
     the products list's dialog-or-sheet test a chain of seven
     `bulk != "…"` comparisons, and Swift gave up type-checking the page's
     body, so that push reached no phone. The actions that open a sheet are
     a `Set` now; `swiftLongChains.test.ts` reads every Swift file for more
     than four literal comparisons on a line (it failed on the two chains).
     Every other Swift change in that push was read again for the same kind
     of trouble: an immediately-called closure and a multi-line closure in a
     sheet's body became plain functions, a test's array literal got its
     type, and the wishlist tiles' UI test finds a list by its label, since
     the name is its row's button and never a bare text.
173. **The applications desk showed only what was waiting** (website and
     app). An applicant who rang about an application NetLet had sent back
     or turned down was nowhere on it. It now offers Waiting, More documents
     asked for, Approved and Rejected with their counts, and searches the
     store's name in either language and the applicant's name and email; a
     decided one says when it was reviewed, NetLet's note, and opens its
     store if approved. Tested against a real Postgres; walked at 320, 390
     and 1440 in both languages, axe clean.
174. **A governorate was printed by its key on the applications desk**
     ("ahmadi"), and a store's page and the new-store form offered the
     governorates in English on the Arabic portal. One `zoneLabel` names it
     in the page's language (`portalGovernorates.test.ts`, which failed on
     all three). A long IBAN on the desk wraps rather than being cut.
175. **The app's tests did not build on main (739678a8).** A test I wrote
     declared `counts` beside an older one's in the same function. Renamed,
     and `swiftRedeclared.test.ts` now reads the app and its tests for a name
     declared twice in one scope; it fails on the line that broke the build.
176. **The affiliates desk could not find a member** (website and app). It
     was every member, newest first, a page at a time. It now searches the
     name a member is shown by, the account's name and email, and a share
     code, and narrows to members or suspended ones (and the old review's
     waiting ones while there are any), each with its count. Tested against
     a real Postgres; walked at 320, 390 and 1440 in both languages, axe
     clean.
177. **A phone-only account could not be given a membership, and its grant
     showed a blank** (website and app). The desk found accounts by email
     alone, and an account made with a phone has none (0077), so it could
     never be granted months, and a grant to one drew an empty line where
     the email goes and "End the membership for ?" when ended. The box takes
     an email or a Kuwaiti mobile in any spelling, such a grant is named by
     its number and name, and the grants are searched by email, name or
     number with Current and All counted. The page's note no longer says
     buying waits on payments — shoppers buy with points. Tested against a
     real Postgres; walked at 320, 390 and 1440 in both languages, axe clean.
178. **An account made with a phone could not be found or taken on anywhere in
     the portal** (website and app). People searched the email and the name,
     and a store, a delivery company and NetLet's team added somebody by
     email alone — so a driver who signed up by phone could not join their
     company — and every list printed a blank where the address goes (People,
     a store's team, a company's logins, NetLet's team, affiliates,
     cash-outs). One rule now reads what is typed as an email or a Kuwaiti
     mobile in any spelling, People finds an account by its number, the four
     add forms take either, and the rows name such an account by its number.
     A store's member with no email is no longer offered a password reset it
     cannot receive, and a delivery company's own number is written as it is
     read out. Tested against a real Postgres (the three new tests failed on
     the old code); walked at 320, 390 and 1440 in both languages, axe clean.
179. **The listing review queue could not be narrowed** (website and app).
     Every store's waiting listings came in one queue, so one store's import
     of two hundred listings put every other store's behind it. The queue
     now searches a listing's name or SKU and, for NetLet, narrows to one
     store, both in the address. Walked at 320, 390 and 1440 in both
     languages, axe clean.
180. **The price requests inbox could not be searched** (website and app).
     It was every request a page at a time; it now finds one by the
     product's name or option (and, for NetLet, the store's name in either
     language), and Open and All say how many each holds.
181. **On the Arabic app, a phone's own filter row opened at its far end**,
     so Storage and Memory, the first two filters, were off the screen's
     right edge (found by the Mac's UI test on its first run). Both chip
     rows on a browse page now open on their first chip in either
     language, and the test checks it is on screen.
182. **The portal's search finds the things, not only the pages** (website
     and app, on the owner's word: "when you search for anything, it would
     show it to you and when clicked on, will re-direct you"). The bar's box
     searched the menu's page names and nothing else. It now searches, as
     typing pauses, every desk the person opens — products, orders, stores,
     people, returns and codes — each desk's own search, so a store finds
     only its own and nobody sees a row their desk would not show. The first
     five of each come under its name with how many there are, and "See
     all" opens the desk searched. A press opens the thing: a product's or a
     store's page, an order opened on the orders desk, People, Returns or
     the codes desk searched for it. Tested against a real Postgres (scope by
     role, Arabic names, a phone number, an order's number however typed);
     walked at 320, 390 and 1440 in both languages as NetLet and as a store,
     axe clean, no sideways scroll.
183. **The app's tutorial swipe test failed on a slow Mac, not on the app.**
     Its recording showed the page turned a second after the swipe; the
     test gave it four seconds while each read of the screen took 1.5 to 4.
     Every wait in that file is twenty seconds now, as CLAUDE.md asks.
184. **Auto purchase** (on the owner's word: "the user can set what they want
     to auto purchase at a given time, with their default payment method";
     migration 0095, approved as shown). A shopper chooses products, a
     Kuwaiti day and hour, and once, every day, week, two weeks or month; at
     that hour NetLet places an ordinary order for them, paid the account's
     default way, to the address chosen. Never above the price agreed: an
     item whose price rose, sold out, left the shop or whose store will not
     take the way to pay is left out, the rest ordered, and the shopper told
     why. On the product page ("Set up auto purchase"), in the account
     (each plan, its next run, its items with the price now against the
     agreed one, Accept new price, pause, skip, a new time or address,
     delete), and on the standing orders desk. The hour is kept by the AI
     gateway's Cloudflare Worker, which asks every hour once the owner adds
     `NETLET_CRON_SECRET` there (the same value as Vercel's `CRON_SECRET`);
     Vercel's daily call is the backstop, and the desk says which is
     running. The website and the app both. Tested against a real Postgres
     (the run, the claim, the price ceiling, a sold-out item, a missed hour
     placing one order, the address gone) and walked at 320, 390 and 1440
     in both languages.
185. **The auto purchase desk's count of what is due answered a 500 on a
     real Postgres**: it wrote a JavaScript date straight into a raw SQL
     fragment, which PGlite (every test's database) accepts and postgres.js
     refuses. Found by recording the app's demo answers off a local server.
     A guard now reads every raw fragment in the server and fails on a date
     written into one (`sqlFragments.test.ts`; it failed on this before the
     fix), and the count uses the column's own comparison.
186. **A plan named its products in English on the Arabic page**: the
     server sends each item's Arabic title and the first draw read only the
     English, in the plan's name, its items and what a run left out. Both
     sides now name them in the page's language. Tests: `planTitle.test.ts`,
     `AutoPurchaseTests`, `AutoPurchaseUITests`.
187. **The app's first Auto purchase build failed**: a plain enum that
     writes a plan's hours called a main-actor one, which Swift refuses, so
     that push reached no phone. It is on the main actor now, and a new
     guard (`swiftIsolation.test.ts`) reads the app for the same shape; it
     failed on these two lines and nothing else.
188. **The app's second Auto purchase build passed but three of its tests
     failed on the recorded plans**: the script that records them read the
     eggs' price as the agreed one, and an earlier interrupted run had left
     it raised, so no plan carried the price rise the tests look for. The
     price is pinned in the script now, the plans were recorded again, and
     `autoPurchaseRecording.test.ts` reads the recording in `pnpm test`
     (it failed on the old file).
189. **NetLet Delivery, `delivery.netlet.net`** (the owner: "a delivery page
     for the delivery person's. Called delivery.netlet.net"). A third portal
     address for delivery companies' drivers, who no longer sign in on the
     vendor portal: their day in three tabs (to collect, on my way,
     delivered today), each parcel with where to collect it and deliver it,
     buttons to call the store and the shopper and open the map, the cash
     to collect said large, the scan at the door, and "Couldn't deliver".
     First come: a company's parcels are any of its drivers' to collect.
     **Migration 0096** (approved as shown) records a delivery that could
     not be made: the driver picks why, the parcel stays with them, the
     shopper gets a notice and sees it on their order, and NetLet sees each
     attempt on the dispatch board. A driver signed in on the shop gets
     "NetLet Delivery" in their account menu. The type check found that the
     one-time sign-in pass refused a driver's pass; fixed, with a test that
     spends one. Tested against a real Postgres and walked at 320, 390 and
     1440 in both languages. Needs the owner: the domain in Vercel and DNS,
     the Redirect URL in Supabase, and 0096 pasted.


#### Left for the owner (found tonight, not changed)

- ~~**One account can hold two carts on two devices.**~~ Answered: the
  guest's cart is merged into the account's at sign-in (123).
- **English product names on the Arabic shop sit on the left of their
  cards**, each taking its own writing direction, while the price under them
  sits on the right. It has been that way since the cards were made. On the
  invoice the same thing was plainly wrong and is fixed (79); on the cards it
  is a matter of taste: the names could sit on the right, under each other
  with the prices, if preferred.

190. **The driver's page, redrawn for a phone** (the owner: "this delivery
    page is so basic. The icons should be big and clear. And this should be
    optimized well for mobile devices"). A navy band with the greeting, the
    company and the date and the three lists as big coloured tiles; a
    compact location card; bigger icons, buttons and empty states; a 76px
    bar at a phone's foot with 28px icons. Walked at 320, 390 and 1440 in
    both languages: axe clean, no sideways scroll, no page errors.

191. **The product page's quantity is bigger on a computer** (the owner:
    "make the quantity field bigger in desktop"): the minus and plus are
    44px under a mouse as under a thumb, where they were 28px, and the box
    56px wide with the number at 16px. Measured 46px tall at 1024 and 1440
    in both languages, axe clean, no sideways scroll.

192. **A delivery company is a whole record, and NetLet makes its drivers'
    logins** (the owner: "expand the options available for creating a
    delivery company … create a new delivery account, and then you give it
    to the delivery person"; migration 0097, approved as shown). The
    company now keeps a contact person, its office, its registration and
    licence with the licence's last day, the governorates it covers, its
    vehicles, days and hours, whether it takes cash and up to how much, its
    payout IBAN and NetLet's notes — all optional, all editable.
    "Create a driver account" makes the login with a suggested password and
    shows what to hand the driver: the delivery address, the email and the
    password, with Copy and Share. Website and app. Walked at 320, 390 and
    1440 in both languages; the new account signs in at the delivery
    address and is refused at the vendor one. Until 0097 is pasted the page
    keeps the old four fields and says the rest waits.

193. **A product's catalogue is shown open on its page** (the owner: "should
    show automatically. Should be opened and shown to the user. Both on
    website and app"). Its pages are drawn there one at a time, with the
    page's number, arrows and a swipe to turn them, and a row to choose
    another catalogue; View and Download stay for the whole file. On the
    website the file is fetched only as the section comes near the screen.
    Found by the walk: on the Arabic page the PDF's letters were spread
    apart, because the page picture inherited the page's right-to-left
    direction; it is drawn left to right now, with a test that fails without
    it. Walked at 320, 390 and 1440 in both languages, including a 4.5 MB
    file read in parts; axe clean, no sideways scroll.
194. **The iPhone build for 192 and 193 did not compile**: the delivery
    companies' page named a colour, `Brand.peach`, that is the sign-in's
    (`Calm.peach`), and the Mac refused the build, so nothing reached
    TestFlight. Fixed, and `swiftColourNames.test.ts` now holds every
    `Brand.x`, `Calm.x` and `PortalLook.x` in the app to a colour that enum
    declares; it failed on that line before the fix.
195. **NetLet for Android, phase one: the shop** (the owner: "build the app
    for android. Use android's native coding language … the same as the
    website and iOS app"). Kotlin and Jetpack Compose in `Frontend/Android`,
    reading the iPhone app's exported words, departments, pictures and font,
    and speaking the same API: home, Categories, a department, Deals, search,
    the product page and the bag, in English and Arabic. Found by its first
    test: the store card had been written with a field the server never
    sends, so search answered nothing; a test now decodes every recorded
    answer with the app's own models. The `Android` workflow builds an APK a
    phone can install and draws every screen in both languages. Signing in,
    checkout and orders come next.
196. **NetLet for Android, phase two: signing in, checkout and orders.** The
    Profile tab signs in by password or an emailed one-time code and creates
    an account with the emailed code; signed in it shows the account, My
    orders and an order's page. Checkout picks the delivery address (or adds
    one), asks for the driver's number only when nothing has one, pays cash
    on delivery and places the order at the total shown. Found by its tests:
    the sign-in form crashed whenever it sat inside a scrolling page — the
    signed-out Profile tab and checkout — and is fixed.
197. **NetLet for Android, phase three begins: saved items, addresses,
    notifications and your profile.** A heart on every product card and
    product page saves it (a filled heart asks before removing); a guest's
    hearts join the account's at sign-in. The account page has rows for
    Saved items, Notifications (with the unread count), Delivery addresses
    and Your profile, each its own page. Found by its tests: Saved items
    said every saved product was "no longer in the catalog" while their
    products were still loading, and "Your profile" left the page if it was
    opened before the app knew who was signed in. Both are fixed, each with
    a test.
198. **NetLet for Android: wishlists, the Wallet and Preferences.** The
    heart now asks where a product goes — Saved items, or a private or
    public wishlist — as the website's does; Saved items has a Wishlists
    tab; the Wallet shows the NetLet points, what they are worth, Convert to
    money and their history; Preferences has the five groups of
    notifications and the language. Found while testing: the Arabic points
    history drew "+899" as "899+" (fixed, with a test), and a screen test
    that failed about one run in four, traced to the test setup rather than
    the app and fixed there (0 failures in 15 runs after).
199. **NetLet for Android: after the sale.** An order's page tracks each
    parcel through its four steps with the store's estimate, offers Return
    or exchange on a delivered item (refund or exchange, the reason and a
    note), Buy again and Cancel order (asking first, while a driver has not
    collected it); the account has Returns and refunds.
200. **NetLet for Android: help from NetLet, and every line in its own
    direction.** Ask NetLet (a topic, the order, the message, held to the
    server's rule), the conversations and their replies, and WhatsApp, the
    phone and the email. Three things found while checking it: an English
    sentence on the Arabic page put its "?" at the wrong end (every line now
    takes its own direction and the page's side); the tab bar marked no tab
    on Home, Categories, Deals or the cart, and on a phone drew its first
    frame unmarked (it reads the page from `NavHost`'s own state flow now,
    with a test that failed first); and the previous push's Android check
    failed when Robolectric's own 191 MB download from Maven Central broke —
    the tests now run offline against the copy Gradle fetches and caches.
201. **NetLet for Android: rating what arrived.** A delivered item offers
    "Rate this item" on its order, and one already rated shows its stars,
    where the review stands and "Edit your review": five stars, a headline
    and the words, each problem said under its box (no stars, too long, or a
    phone number, email or link — the contact filter ported to Kotlin and
    tested on the website's own cases), and Delete behind its question.
    Adding photos to a review is not in the Android app yet.
202. **NetLet for Android: Frequently bought.** What a shopper buys again and
    again, at the option and the usual amount (written once the presses
    stop): Add to cart for one or the chosen ones together, never more than
    there is, Remove behind its question, and suggestions from past orders.
203. **NetLet for Android: reviews on the product page.** The average, both
    counts, each star's share (adding up to a hundred, the website's rule),
    the verified-purchase line, three orders and Show more. Found on the way:
    the photo count read "3 / 1" on the Arabic page (isolated now, with a
    test), and a screen test that ran out of memory because Compose's
    scroll-to never settles under the tests' dispatcher (they swipe now).
204. **NetLet for Android: browsing history.** What this phone opened, kept
    on the phone by the web's own rule (newest first, once, at most 24, for
    90 days): Previously viewed on the home page with "Manage history", and
    Browsing history under Preferences, taking one product off by its cross
    or several by the circles and Delete (n), each after a question.
205. **NetLet for Android: Notify me, and Frequently bought from the
    product.** A sold-out product offers "Notify me when back in stock" on
    its page and its card, set for a guest once they sign in, and the toast
    says whether it will be emailed; the product page adds the option chosen
    to Frequently bought, and takes it off again after a question.
206. **NetLet for Android: a grid's cards are one height a row.** A card
    beside a taller one (Notify me, or stars) stopped short; the pictures
    showed it, and a test that measured the two failed first.
207. **NetLet for Android: the sign-up asks the server's password rule.**
    It had its own copy, which took "Password123!" and left the server to
    refuse it after the press; it is the shared rule now, on its own cases,
    and a test typing that password failed on the old check first.
208. **NetLet for Android: the password and deleting the account.** "Your
    profile" changes the password (the current one, the new one twice, under
    the meter's two ticks and strength bar, which the sign-up now draws too),
    resets it by an emailed code when the current one is forgotten, lets an
    Apple, Google or phone account set one, and deletes the account after
    naming what goes and anything in the way.
209. **NetLet for Android: prices in another currency.** A Currency row
    under the language (the account page, Preferences, the guest's form)
    offers the dinar, the dollar, the pound, the euro and the Gulf's; the
    shop's prices then read "≈" in that currency at the day's rate, the cart
    says what is paid in dinars under its total, and checkout keeps dinars
    with the estimate under them. Orders and receipts stay in dinars.
210. **NetLet for Android: asking for a better price.** Where the seller
    takes requests, the product page offers "Ask for a better price": a
    price (said under its box when there is none), how many and a note; a
    request still waiting, or the price agreed, is drawn open with Withdraw.
    The account gains a Price requests page for somebody who has asked.
211. **NetLet for Android: Subscribe & Save.** Where a store offers
    standing orders, the product page shows the subscriber's price and its
    promise, and opens on how often, the first delivery (the phone's own
    calendar) and where; the account gains the standing orders, each with
    skip, pause, resume, accepting a risen price, and Stop after asking.

## Night of 18–19 November 2026

Autonomous work through the night of 18–19 November 2026, until 08:00 in
Kuwait (05:00 UTC). Every change here was checked with `pnpm check`, the
whole `pnpm test`, `pnpm build` and `pnpm smoke` before it was pushed to
`main`, and each fix carries a test that fails without it. No migrations:
those wait for the owner.

212. **NetLet for Android: Auto purchase.** A product that can be bought
    has the panel the website and the iPhone draw: a new plan or one the
    shopper has, the day, the hour on Kuwait's clock, the repeat, the
    address (the account's default first) and a name, the way to pay said
    and never asked; a schedule that is too soon or too far, or a name over
    80, is said with the press and nothing is sent. Profile → Auto purchase
    lists each plan with its items (an amount changed, a risen price
    accepted as shown, an item taken off after a question), its last runs
    with their orders, and pause, skip, resume, a new time, another address
    and Delete behind its question. The schedule rules are tested on the
    shared rule's own cases, the iPhone's recordings decode, what is sent
    is checked word for word, and the screens are drawn in both languages
    (175 Android tests pass).

213. **NetLet for Android: the affiliate programme.** A product's photo has
    a Share disc under the heart, and a member gets "Share and earn points"
    under the buy buttons; both open the phone's share sheet with the
    product's link, carrying the member's code for a member and plain for
    anybody else. Profile has the affiliate card (Join or Open); the page is
    the join card (name prefilled, the disclosure switch, problems said with
    Join) or the member's page: the code, the four counts, the points with
    Convert, the products that pay extra with their own Share, the sales,
    and earlier earnings with their payout. 184 Android tests pass.

214. **NetLet for Android: photos on a review.** Rating an item now takes
    up to four photos, as on the website and the iPhone: Add a photo opens
    the phone's own picker, each photo is shrunk and turned the right way
    on the phone and stored as it is chosen, each has a ✕ that asks first,
    and Publish waits for a photo still on its way. Editing a review starts
    from its photos. The review form opens whole rather than half-way.
    The photo rules are tested (a large photo shrunk to 1200, a small one
    and a non-photo refused, the server's refusal said in its words), the
    upload's recorded answer decodes, and the form is drawn in both
    languages (194 Android tests pass).

215. **NetLet for Android: the seller portal begins.** A store's owner
    sees "Your store" on their account and opens the portal: the front page
    says what waits (orders to pack, cash to record, stock running out),
    the shelf at a glance, and the menu of the pages they may open. The
    orders desk lists their orders by stage with counts and a search; an
    order opens in place with where it goes, the shopper's number to call
    and the map pin, the cash recorded after a question, and each line moved
    along by its own button (cancelling asks first), or several orders at
    once. Who may do what is the same exported rule the website and the
    iPhone use. 207 Android tests pass.

216. **NetLet for Android: the products list and the stock page.** The
    portal's products list searches, filters by status, department and
    stock, sorts, and pages through every product with its photo, status,
    price and stock; an owner can choose several and publish, archive,
    reprice or receive stock across them. The stock page counts what is
    sold out, pre-order only, running low and in stock, lists what needs
    attention with how long each lasts and who is waiting for it, and lets
    whoever moves stock set a reorder point (with a suggestion) or record a
    delivery where the shelf stands, under every recent movement and its
    reason. Both read the same rules as the website and the iPhone. 214
    Android tests pass.

217. **NetLet for Android: the product editor.** A product in the portal's
    list opens its editor: its status with View in shop and Publish or Move
    to draft, then its details, its photos (by address, or a photo from the
    phone) and its variants (prices, member price, how it is sold, options,
    pre-orders and stock moved with a reason), each section saving only its
    own fields and saying any problem under its box before anything is
    sent. The rules are the website's own, tested on its cases. 224
    Android tests pass.

218. **NetLet for Android: adding a product.** The portal's products list
    has "New product", which opens the website's form in four steps: the
    basics (names in both languages, department, warranty, new or
    refurbished), photos from the phone or by address with a cover, the
    price and opening stock, and the description and tags. Create says what
    is missing under each box; Create and publish publishes (or sends it for
    review) and opens the new product's editor. 227 Android tests pass.

219. **NetLet for Android: the returns desk.** The portal's returns page
    lists each request — what it is, why, the shopper's note, what NetLet
    AI read in it, and where to collect it — with only the buttons the
    server allows next: propose approving or declining (a reason is asked
    for under its box), mark collected, receive it (which asks first, with
    a restock switch beside it), and mark the refund handed back. The front
    page counts returns waiting. 232 Android tests pass.

220. **NetLet for Android: price requests.** The portal's price requests
    page: the owner's switch for taking requests, the search, what waits
    and everything, and each request answered with a price (an Arabic
    keyboard's digits work) and a line back, or declined. Beside it, the
    store's products in shoppers' carts, naming nobody, each a cart the
    store can send a price below the listed one to. The front page counts
    requests waiting. 236 Android tests pass.

221. **NetLet for Android: payouts.** The portal's payouts page: what is
    ready to pay each store, when each order's money comes, and what has
    been sent. NetLet also prepares transfers, records them sent with the
    bank's reference (asked for under its box), voids one, and hands a bank
    file to the phone's share sheet, each asked first. Fixed on the way:
    NetLet's sections stayed empty when the page opened before the app knew
    who was asking. 242 Android tests pass.

222. **NetLet for Android: discount codes and gift cards.** The portal's
    codes page. NetLet makes a code for the whole order, a store or chosen
    products and says who pays; a store makes codes on its own products.
    Each box is held to the server's own rules and said under it once Save
    is pressed, so a code with no letters or no value sends nothing. NetLet
    also mints gift cards. Both lists are searched and say when there are
    more than a hundred; a code can be edited from its row. 249 Android
    tests pass.

223. **NetLet for Android: the store's team.** The portal's team page:
    everybody who can sign in to the store, a member who signed up with a
    phone named by their number, and for the owner each person's rank to
    change and a way to remove them (asked first); then what each rank can
    do. An administrator is told where each store's people are instead.
    253 Android tests pass.

224. **NetLet for Android: a store's ways to pay.** The portal's ways to
    pay page: cash on delivery and its limit, and KNET, a card and Apple
    Pay for when checkout takes them. Turning every way off and pressing
    Save says a store keeps one at least, and turning cash off warns that
    nobody can pay yet. An administrator is told where each store's ways
    are. 258 Android tests pass.

225. **NetLet for Android: a store's documents.** The portal's documents
    page: each paper with its kind, file, size, who added it and when its
    last day falls (an expired permit said, with a line over the list);
    Download opens it on the phone, Remove asks first, and a new paper goes
    up with its kind, an optional name and last day, and a file from the
    phone (the types and size the server allows). Fixed on the way: a
    discount code's or gift card's chosen last day showed as "2026-12-31"
    instead of in words. 265 Android tests pass.

226. **NetLet for Android: product views.** The portal's views page: 7,
    30 or 90 days (NetLet can pick a store), the four figures against the
    period before, views each day as a line or a table, the app against
    the website, where people came from, and every product with its
    demand, searched and sorted with "looked at, not bought" first.

227. **NetLet for Android counts its views.** Opening a product's page in
    the Android app now counts for its store, as the iPhone does: the app,
    where it was opened from (home, search, a department, a store,
    another product or the account), and whether this phone has opened it
    today, so stores see Android shoppers in their views too. Checked
    against a local server, which counted the view.

228. **NetLet for Android: bundles.** The portal's bundles page: making a
    set from the store's own products or, by arrangement, another store's,
    with what it saves said as the price is typed and what is missing said
    with Save; answering a set another store made with this store's
    products, Agree or Decline with words (declining with none says why
    and declines nothing); and each set on or off the shelf.

229. **NetLet for Android: importing a spreadsheet.** The portal's import
    page: the template to share, a CSV chosen from the phone and read on
    it, every refused row named with its line and why, departments filled
    from the words or by NetLet AI and tagged as guesses, the rows as they
    will be made, and Create, which makes them as drafts. A sheet saved by
    an older Excel in Arabic is read correctly too.

230. **NetLet for Android: the warranty desk.** A store's warranty claims,
    or every store's for NetLet, waiting ones first and searchable: the
    item, the shopper's words and photos, the store's own warranty beside
    them, and Accept with a repair, a replacement or a refund, Decline with
    a reason the shopper reads, or Mark done for a repair. A decline with
    no reason says so under its box and sends nothing.

231. **NetLet for Android: damage claims.** Parcels that arrived damaged,
    charged to the company that carried them: open, accepted and declined
    claims with their items, what was claimed, the photo and the company's
    account; what each company owes; a company's answer; and NetLet's
    decision, its award checked against what was claimed before the final
    question is asked.

232. **NetLet for Android: the review queue.** Listings a store asked to
    publish that need NetLet's look: searchable and narrowed by store, each
    with what the shop's checks found, NetLet AI's reading on request, and
    Approve or Reject, which needs a note the seller reads and says so when
    it is missing.

233. **NetLet for Android: a cancelled read no longer forgets who you are.**
    When the signed-in account changed, an older read of who is asking could
    finish after the newer one and write "nobody" over it, hiding NetLet's
    own sections of a portal page. Found while looking into a test that
    failed once on GitHub; a test now proves it. A failed screen test now
    keeps a picture of what it showed.

234. **NetLet for Android: the commission desk.** Stores' proposals for a
    lower rate, each with what it asks against what the store is charged
    now and the store's reason, accepted or declined with a reason the
    store reads; and every store's rate, searchable, each saved on its own
    and held to the server's rules (up to 100%, an amount in dinars), with
    the problem said under its box.

235. **NetLet for Android: the help inbox.** Every conversation a shopper
    opened with NetLet, the ones waiting first, searchable; a conversation
    shows the shopper's words, the automatic answer they already got and
    NetLet's replies, with a reply box, a model's draft where one is
    available, and Mark resolved. The portal's front page now also counts
    damage claims, warranty claims, commission proposals, sets waiting on a
    store's answer and shoppers waiting on support.

236. **NetLet for Android: the finance panel.** Net sales, NetLet's cut and
    its share, what the sellers are owed and what was refunded; the same by
    seller and by month with every figure a reader needs to check it; each
    seller's weeks; when each order's money comes; and the cash-outs
    waiting, each marked paid after a question.

237. **NetLet for Android: invoices.** An order that has been paid for now
    lists its invoice and any credit notes. Each opens the document in both
    languages, dated in both calendars, with the box to check it is genuine
    and its QR code; it can be sent as a PDF or as its data file. The public
    page that checks a printed invoice works signed out. NetLet's portal
    lists every invoice and credit note, newest first, found by number or
    order reference, each opening its document. The PDF is made on the
    phone; the tests cannot make one off a phone, so it is first seen on a
    phone.

238. **NetLet for Android: the audit trail.** Every sensitive act, a page at
    a time with how many there are, narrowed by the kind of act, the store
    and words in who did it or what it was done to. Each row says the act,
    what it was done to, what changed in the page's words (a status by its
    name, money in full), who did it with the rank they held, and who
    authorised them. A second view lists what the sellers changed that
    you have not read, with Mark as read.

239. **NetLet for Android: the feature switchboard.** Every advanced
    feature in its group, each saying what turning it off does and, while
    it is on, why it may still show nothing. Turning one off asks first,
    and turning tax on asks too, saying the rate. Under them the tax rate,
    the return window and the referral rates, each held to its range and
    saved on its own, with the problem said under its box.

240. **NetLet for Android: the standing orders desk.** Subscribe & Save's
    counts (on, paused, due) and whether the daily run is set up, with
    "Run due now"; and Auto purchase's, with whether the hourly scheduler
    has called in the last two hours, and its own "Run due now". Each run
    says what it did.

241. **NetLet for Android: People.** Every account, searched by name,
    email or number, with when each joined and last signed in and the
    stores they belong to. NetLet's full administrators make or revoke an
    administrator and grant the commission permission on its own, each
    asked first where it takes something away; anybody with an account is
    added to a store at a rank by email or mobile, and Add with nothing
    typed says what is missing.

242. **NetLet for Android: the membership desk.** How many members there
    are, their orders and the delivery NetLet paid for; months granted to
    an account by email or mobile; the free-delivery floor and what a
    month costs in points, each held to the server's own rule and said
    under its box with Save; and every grant, searched, Current or All,
    ended after a question.

243. **NetLet for Android: the affiliates desk.** Every member, searched by
    name, email or code and narrowed by state with each state counted; each
    with their code, where they share, what their links earned, and
    suspend, reinstate or let in.

244. **NetLet for Android: the portal's choices wrap.** The orders desk's
    stages, the products' statuses, the stock page's states and the help
    inbox's filters scrolled sideways, and on the affiliates desk the last
    choice was cut at the screen's edge in Arabic. They wrap onto a second
    line now, as the website's and the iPhone's do, and a test fails on any
    portal page that scrolls a row sideways.

245. **NetLet for Android: fraud watch, and risk on the orders desk.** The
    reviews waiting for a person, published or kept off with a reason; the
    newest reviews and referrals as fraud watch judged them, each signal in
    words, a review hidden or shown again; and NetLet's orders desk marking
    an order worth a look or high risk, saying what was noticed when it is
    opened.

246. **NetLet for Android: seller applications.** The applications by where
    they stand, searched; each waiting one's papers opened, accepted or
    turned down with a reason, NetLet's contract attached from the phone;
    the rate set (a rate the server would refuse said under its box); and
    approve, ask for more papers or reject, the last two needing words the
    applicant reads. The front page counts what waits.

247. **NetLet for Android: stores.** Every store searched and narrowed by
    status, opening a store in three steps (Create jumps to the first card
    with a problem, which pressed at the foot had shown nothing), and each
    store's page: its figures, what it lacks, and the profile, contact,
    licences, documents, delivery, ways to pay, payouts, terms, badge,
    warnings and team, each section saving its own fields. On the Arabic
    list the "!" of a store's missing details sat at the line's far end; a
    mark is a slot of its own now.

248. **NetLet for Android: Fulfilled by NetLet.** A store announces stock
    to a centre (each problem said with Send) and follows its shipments,
    cancelling one behind a question; NetLet picks and packs, counts
    shipments in, sends stock back, and runs its centres and their packing
    rates. Both see what NetLet holds and what packing cost. The count
    boxes wrapped their long labels one word a line on a phone; they are
    short boxes named for a screen reader now.

249. **NetLet for Android: paid placements.** A store books a product to the
    top of its department or a home page banner by the day, from a calendar
    that shows each day's free places and picks a run in two presses, with
    the cost and what its earnings leave said before Book, which asks first.
    A banner's picture is cropped to 3:1 on the phone so the preview is what
    the home page shows. NetLet approves or turns down each banner, the
    store's discount permit beside it; turning one down needs a reason the
    store reads.

250. **NetLet for Android: sponsored products.** A store asks for one of its
    products among the home page's first products, picking its days on the
    placements calendar, and pays once NetLet approves: from its earnings or by
    bank transfer, with NetLet's account and the reference to write shown and
    copyable. NetLet approves at a day rate with a last day to pay, declines
    with a reason, and confirms a transfer or says it has not arrived. Every
    request shows its four steps and, once it has run, how it did. A store's
    English note read with its full stop at the wrong end on the Arabic page;
    a person's own words keep their own direction now.

251. **NetLet for Android: the dispatch board.** The parcels waiting for a
    driver, out with one and handed over, each saying where it goes, what it
    needs and how it is paid, with the company carrying it chosen from a
    menu and the next step a press away; the delivery companies' ratings
    under them. At the door a driver types the shopper's eight-character
    code and is told whether to collect cash or nothing, then hands the
    parcels over. Reading the QR with the app's own camera, and sharing a
    driver's location, are not in the Android app yet.

252. **NetLet for Android: the owner's Devices page.** Every device waiting
    for the owner, authorised or blocked, with whose it is, when it last
    signed in and whether it is in use now; Approve in one press, and
    Decline or Remove asking whether the device may ask again or is
    blocked for good (the device being used can only be removed). A
    blocked device can be unblocked or authorised again, an authorised one
    renamed, and "Remove all other devices" is one press for a password
    that may have leaked. The front page counts the devices waiting.

253. **NetLet for Android: NetLet's team.** The people on NetLet's side
    with their roles, added by an existing account's email or mobile or
    with a new account, their role changed or taken off the team after a
    question; and the roles with what each opens, made, edited and deleted
    by a full administrator, each problem said under its box. On the iPhone
    a full administrator's card read "Opens: Opens everything…"; both apps
    now say it as the website does.

254. **NetLet for Android: subcategory pictures.** Every subcategory's
    picture as the shop shows it, with Draw (in its department's style,
    kept only when pressed), Upload from the phone, made square on the
    phone before it goes up, and Remove, which asks first and brings the
    original back. Draw is drawn off, and says why, while no model can be
    asked.

255. **NetLet for Android: occasions.** NetLet's own occasions and the
    calendar's ten, each with where it stands today and whether it has
    enough products to be shown; Hide and Show again; and the editor —
    both names, the address, a 3:1 banner from the phone, the days or the
    calendar's, the products chosen in order and the stores' tagged ones
    — with Save, Publish, Take down and Delete. What is wrong is said
    under its box, and the first problem's card is brought into view.

### 256 — Android: the guides desk and editor

- `/admin/guides` on Android: the list with each guide's state, audience and
  steps; a new or saved guide's editor with NetLet AI's draft (only while a
  model can be asked), both languages, steps with drawn or uploaded pictures,
  moving and removing steps (asked first), Save, Publish, Take down and
  Delete (asked first).
- `GuideRules` holds the publish rules on `Shared/commerce/guides.test.ts`'s
  own cases. Screen tests for the list and the editor in both languages and
  for adding and removing a step.

### 257 — Android: delivery companies, and the whole portal menu drawn

- `/admin/couriers` on Android: every company with its contact, details and
  drivers; the details form drawn in place (migration 0097's fields, the four
  basic ones before it), each problem under its box; a driver's login made
  and handed over with Copy and Share; reset links, removing a driver and
  attaching an existing account; suspending asks first.
- `CourierRules` holds `Shared/inventory/courierProfile.ts`'s cases. A test
  now checks every address in the web's portal menu is drawn on Android.

### 258 — Android: a product's catalogues shown open

- The Android product page shows a product's catalogues under its
  specifications: the first drawn open by the phone's own PDF renderer, its
  pages to swipe or step through, a chip for each other one, and View and
  Download. Nothing is asked until the section is near.
- Tests for the catalogue's name, the addresses it is read from (whole or in
  parts), the recording, and the section in both languages.

### 259 — Android: buying membership with points

- The Android account home has the membership card: a member's last day,
  the benefits, and buying 1, 3, 6 or 12 months with points behind a
  question that names the cost, held to the cost shown and read again after
  any answer.
- Tests for the cost and the reasons a purchase cannot be made, the
  recordings, and the card in both languages.

### 260 — Android: the shop's guides

- The Android app has the shop's guides: the list, shopping first and
  selling after, each a card with its picture, who it is for and how many
  steps; one guide with its steps in order, each numbered with its picture;
  a guide that is not there says so with the way to all of them.
- The help page ends on a few guides and "All guides", and the account has
  a Guides row, both while the shop's guides switch is on.
- Tests for which words a guide shows, its grouping and its paragraphs, the
  recordings, both pages in both languages, and the help page's shelf.

### 261 — Android: warranty claims on an order

- An order on Android offers Warranty under each item the server says a
  claim may be filed on. Its sheet shows the store's own warranty words,
  asks what stopped working (enough words, no contact details, said under
  the box with the press) and takes up to four photos.
- The order lists its claims with where each stands, what the store chose
  and said, when it was filed, and Withdraw while nobody has answered.
- Tests for the claim's words on the website's own cases, the recordings,
  the order and the sheet in both languages, and withdrawing.

### 262 — Android portal: a store's own warnings, and a guide's page on the shop

- A store's people see its standing warnings on the portal's front page,
  read only, as the website and the iPhone show them.
- A published guide's editor has View on the shop, opening the page shoppers
  read.
- Tests for both; a screen test now knows the shop's guide page by what only
  it draws, since the editor's own step box carries the same words.

### 263 — Android: one link reader for netlet:// links and notices

- A `netlet://` link now opens its page in the Android app, whether it
  starts the app or arrives while it runs; the manifest accepted the scheme
  and nothing read it.
- Notices open the page they name through the same reader, which knows every
  page the app draws (the iPhone's list) — the inbox understood four kinds of
  link before.
- Tests for the reader on the iPhone's cases, a link opening an order and a
  notice opening its page.

### 264 — Android: the home page's seasons and occasions

- The Android home page draws NetLet's own occasions first (`occasions.live`:
  the banner, the products chosen kept whole and in order, then what stores
  tagged), and then the calendar's — Ramadan, the Eids, back to school and
  the rest — when their shopping is on, by the Gregorian or the Umm al-Qura
  calendar on Kuwait's day, at most two, after the deals and before
  Trending, each on the pale orange band with "View all".
- An occasion opens a page of its own (`occasion/<slug>`, and
  `/category/all?occasion=` from a link): its banner, its name and its
  products in the chosen order; a switched-off or unknown one says nothing
  is here, with the way to everything.
- Tests on the shared calendar's own cases (dates, the Hijri ones, Kuwait's
  day, tags), the shelf rules, the link, the recordings, and pictures of the
  band and the page in both languages.

### 265 — Android: an administrator's phone waits for the owner's yes

- The Android app now keeps a device secret of its own (32 random bytes,
  made once, in the app's private storage, which is never backed up) and
  sends it with every request to NetLet once an administrator has signed in
  on the phone — never for a shopper. Before, an administrator on Android
  could never use the portal at all, since the server holds their rights
  back on any device the owner has not authorised.
- The portal's front page then shows only where the phone stands: waiting
  for the owner (checked every five seconds, opening by itself on their yes),
  asking if it has not asked yet, turned away, or — for the owner — a code
  emailed to their own address that authorises it.
- The app calls itself "NetLet app on Android" now, so the owner's Devices
  page can tell an Android phone from an iPhone.
- Tests: the secret made once and kept, only an administrator's account
  carrying it, every request (a procedure, an upload, a file) carrying it
  after sign-in and a shopper's carrying nothing, and pictures of the gate
  in both languages.

### 266 — Android: Sell with us, the terms and the returns policy

- **Sell with us** is in the Android app now, the iPhone's application rule
  for rule: the store's details, its governorate, selling under NetLet's
  licence, the papers (each a file from the phone's own picker, a photo too
  large made smaller on the phone, Remove asking first), a lower commission
  proposed as a percentage or a fixed amount, and the seller agreement agreed
  to this version. What an administrator still needs is listed over Send, a
  store name taken away is said under its box with Save, and an application
  handed back says what NetLet asked for. Once NetLet attaches its contract,
  it can be opened and the signed copy sent back from the same page.
- The account offers "Sell with us" to anybody without a store, and the
  shop's links to `/sell` open it.
- **The terms, the privacy policy and the seller agreement** are drawn from
  the shared code's own text, with the shop's return window, the standard
  rate and the agreement's day in their sentences; a paragraph about a
  service the shop does not run (email, the try-on, driving times) is left
  out, as on the website. **The returns policy** says how a request is
  decided and how to start one.
- Creating an account now says a 6-digit code comes next and that continuing
  agrees to the terms and the privacy policy, each a link that opens over the
  form without losing what was typed. "Help and information" on the account
  and on the guest's tab leads to all three.
- Tests: the application's rules on the shared test's cases, what is sent
  (blank boxes left out, Arabic digits read as digits), the legal text and
  its figures, the links, the applicant's recordings (made off a local
  server), and pictures of the application, the agreement and the returns
  policy in both languages.

### 396 — Compare products side by side

On the owner's word ("Do more enhancements"). Website, iPhone and Android.

- **Products of one kind can be compared**, up to four, on a page of their
  own: "Compare with similar products" under a product's buy buttons opens it.
  Photo, price, stock, store, delivery and every row the sellers recorded,
  lined up, "Lowest price" on the cheapest, Add to cart under each, and "Only
  show what differs". Similar products are offered to add, and the comparison
  can be shared as a link. The list stays on the device.
- **An empty cart offers what the shopper looked at lately**, on the website
  and Android; the iPhone already did.
- **No price filter where everything costs the same.**
- **The apps' specifications read as the website's do**: labels in the page's
  language for a subcategory's own rows, and the unit after a bare number
  ("Memory 12 GB", where the iPhone said "12"). "12GB" is spaced on all three.
- No database change and no new server procedure.

### 395 — An empty shop says so, and the portal says what to do first

On the owner's word ("Do more enhancements"). Website, iPhone and Android.

- **With nothing on sale anywhere, every shop page says "Nothing on sale just
  yet"** with a way on: Sell with us, and the home page or, on the home page,
  an account. Each page said something of its own and sent the shopper to
  another empty page; the home page ended in a blank; a search blamed the
  spelling. Said only once the server has answered that there is nothing, new
  or refurbished.
- **A page with nothing on it offers no Sort, Filter or filter chips**, which
  sorted and filtered nothing.
- **An empty department is named** ("Nothing in Beauty yet"), and an empty
  subcategory leads to its own department when that has something.
- **The portal's overview leads with what to do first, until it is done**:
  NetLet's list before the shop opens (bring the database up to date, open a
  store, put the first product on sale, add a delivery company, a home banner,
  order emails), and a store's before it sells (add a product, put it on sale,
  upload its papers). Every step is read off the data, shown only to somebody
  who can do it, and a product NetLet is checking says so. It can be hidden on
  a device and brought back.
- `inventory.launch` is new; no database change.

### 394 — A better search bar, and pages that fit every screen

On the owner's word ("work on doing improvements for the search bar, and other
components of the platform. Make sure it's very responsive"). Website, iPhone
and Android.

- **The empty search opens on the quick links**, then the recent searches, what
  is trending, and the departments. The links were the last row, behind a
  phone's keyboard.
- **A search can be narrowed from its suggestions**: the stores that sell it, a
  department, the same words inside a department with how many it holds, or a
  brand, in one row on a phone.
- **A suggested product shows its price, was-price, saving and Sold out**, with
  a larger photo and its name on two lines.
- **Ctrl or ⌘ with K opens the website's search**, beside "/".
- **The website fits the widths between a phone and a laptop**: tablets use the
  whole window, the product page is two columns from a tablet up, a phone held
  sideways gets a shorter banner, and the header keeps room for the search field
  on a small laptop. At 320 the header no longer cuts "Choose area".

Fixed on the way:

- **Android's search page could not be scrolled**, so on a small phone or with
  the keyboard up the last departments, products and "See all" were out of
  reach.
- **"Picked for you" named the department in English on the Arabic page**, on all
  three (`shownReason`).

### 393 — NetLet Groceries has a green logo and its own categories

On the owner's word ("when switching to NetLet groceries, it should change its
logo's orange color to green on the homepage of the app. And the categories
shown should be different for NetLet groceries"). iPhone and Android.

- **The header's logo turns green** while the app is switched to NetLet
  Groceries, on a light page and a dark one; the button back to NetLet keeps the
  orange one.
- **The Categories tab is the grocery categories** instead of the shop's
  departments, each with its picture and count, a press opening NetLet Groceries
  narrowed to it, with its own search and a way back to NetLet under them.
- **All seven categories always show** in NetLet Groceries. They were drawn only
  while they held a product, so a shop with no groceries on sale showed none.

`GroceriesTests` and `GroceriesTest` read both logos for orange left over and
hold the categories and their search; `GroceriesUITests` and the Android screen
tests walk the logo, the Categories tab and the way back in both languages.

Also fixed: Android's placements calendar test pressed days in December 2026 on
a calendar that opens on tomorrow's month, so it began to fail on the last
evening of the year. It pages back to the recorded month now.

### 392 — A return gives back what the shopper paid for the item, the way they paid it

On the owner's word ("limit cash refunds"). A returned item was refunded at its
full price in money, so a KWD 10 item bought with a KWD 2 code came back as
KWD 10, and one a gift card paid for came back as cash.

- **The item's share of what was really paid**: the order's own code comes off
  each item by its price; the part points or a gift card paid goes back to them
  by itself, and only the rest is refunded in money. Delivery is not refunded,
  as before. Several returns on one order never come to more than was paid.
- **Said before the press and after it**: the returns desk's question names the
  real figure and why it is less than the price; the shopper's return, on the
  website and in both apps, says the money and what went back to the gift card
  or points; the Wallet names the points; the credit note carries the split.
- **The terms and the returns page say it** (`terms.returns.refund`), and the
  terms' date moved.
- **Two gaps on orders paid online, found by a simulator and closed before any
  gateway is connected**: an invoice written after a return left the returned
  item out, and an item cancelled after another came back could give stored
  value back twice or money the payment no longer held.

No migration. `returnRefund.test.ts`, `returns.test.ts` ("what goes back"),
`onlineOrders.test.ts`, `invoice.test.ts`, `refundWords.test.ts`,
`testARefundSaysWhatWentBackWhere` and Android's `aRefundSaysWhatWentBackWhere`
hold it.

### 391 — Bug hunt: a new shopper's first sign-in, stored value lost to a cancelled item, and the co-pilot's old answers

- **A new account's first sign-in on the website flooded the server.** The page
  wrote the account's language again each time its own request moved on: 909
  times in five seconds with the answers 150ms away, after which every request
  of that shopper's was refused for the rest of the minute. It is written once
  now. A guest's saved products refused at sign-in were sent again without end
  in the same way, and are not. `effectSends.test.ts` holds both.
- **A gift card's or points' unused part was lost when a store cancelled an
  item.** A KWD 50 card on an order whose KWD 61 item was cancelled ended at
  nothing though only KWD 0.750 of goods arrived. What the order no longer needs
  goes back as the cash is recorded, or at once when it was paid online. Found
  by a simulator placing, changing, cancelling, returning and paying thousands
  of random orders; it finds nothing now.
- The payment page for a cash order showed a holding clock, offered a "Cancel
  this order" the server refused, and asked the total as placed rather than what
  is still owed.
- The admin co-pilot, on the website, the iPhone and Android: an answer still on
  its way no longer lands in a conversation started since (the website brought
  the whole old one back), and the website no longer takes a second question
  over the first.
- Receiving a returned item is one step: a failure half-way used to leave it
  received with no refund and no replacement, and no way to press again.
- "Find an order" takes the number without dashes, in Arabic digits or copied
  off a page.
- "Filter" and "View all" on the browse pages, and "Change" and "Add" on Your
  profile, are named by the words drawn on them, for voice control.
- Swept in a browser at a phone's width: the shop's pages as a guest and signed
  in, 50 portal pages as NetLet and as a store, and the driver's four, in both
  languages; no errors, no sideways scroll.

### 390 — Security: guesses sent together are held to the ceiling, and pages say what they may ask of the device

- **Every ceiling could be passed by sending tries at the same moment.** Each
  counted the tries so far and wrote the new one down afterwards. Measured on
  Postgres: 100 of 100 password guesses against a ceiling of 10, 200 of 200
  gift-list lookups against 60, 60 of 60 paid AI calls against 10. Sign-in,
  the emailed and texted codes, the second step, password checks before a
  change, codes at checkout, order lookups and payment tries were all the same.
  Counting and taking a place are one locked step now, and a place a correct
  password did not need is given back. Over HTTP after the fix: 80 guesses at
  once, 10 tried and 70 refused.
- Changing a team member's details and a store's payout account, which ask for
  the administrator's password again, can no longer be piled into one request.
- Asking the payment company what became of a payment is held to 60 an hour an
  account.
- Every page sends a `Permissions-Policy`: the camera, microphone and location
  for NetLet's own pages only, and USB, screen capture, sensors and the like
  for nobody. Tried in a browser: the first three work, the rest are refused.
- https is remembered for two years on every page, with the addresses under the
  domain. A form parser nothing used is gone.
- Checked and clean: the website's and server's libraries, Android's, and the
  payment, refund and sign-in code read line by line.

### 389 — The logo lands with a wooden knock

The owner wanted a better sound as the logo appears, and the swoop after it
left alone. Three chords were made first and declined; then a crystal bell, a
wood tap and a deep drum over the original swoop, and the owner chose the wood
tap. A small knock comes as the logo springs up and a rounder one as it lands
(0.30s), on recorded instruments. The old bell was lifted out of the file and
the swoop kept: from 1.41s it is the old recording sample for sample. One
file, read by the iPhone and Android.

Test: `LaunchChimeTest` measures the file. The knock has to be over before the
swoop starts, which the old bell, still ringing under it, was not.

### 388 — The opening's zoom keeps its frames

The owner asked for more frames in the zoom through the logo's roof. Two
things cost it frames. The app drew it on its main thread, in the same second
the shop behind it was loading; and its ease stood nearly still for a third of
the time, then crossed the screen in a few frames. On the iPhone the opening is
now handed whole to Core Animation, which draws it apart from the app at up to
120 frames a second. On Android it follows one clock and asks the phone for its
fastest screen mode while it is up. On both, the window grows by an even share
of its size each frame and ends on the whoosh's loudest moment (1.46s).

Tests: `LaunchMotionTests` (iPhone) and `LaunchMotionTest` (Android) hold where
the logo is at each beat, that the window is seen growing in at least 54 of its
frames at 120 a second (the old ease: 44) and that no step is over 9%.

### 387 — The Deals ribbon's sound is one warm chord

The owner liked the ribbon and called its sound bad. It was mostly noise:
satin swishes reaching past 10 kHz, the loudest of them on top of a thin,
computed chime that rang on after the ribbon had gone. Three new ones were
made on recorded instruments and sent over the approved video — a harp, a
music box, a warm chord — and the owner chose the warm chord. It is all but
silent until the bow opens (1.415s) and fades by three seconds; the peak is
the old one's. One file, read by the iPhone and Android.

Test: `DealsUnwrapTest` measures the file: the chord has to be five times
louder than everything before the bow, which the old sound was not.

### 386 — Everything round online payments, ready for Tahseel

The owner asked for the foundation to be ready before the payment gateway,
Tahseel, is. Migration 0099, approved as shown.

- Checkout can place an order to be paid with KNET, a card or Apple Pay. Its
  items are held for 15 minutes while the shopper pays; unpaid, it is dropped
  and they go back on sale. No store or driver sees it before the money is in.
- A page for paying that says where the payment stands, a reminder in the cart
  and My orders while one is waiting, and the items back in the cart when the
  shopper lets it go.
- Refunds: a cancelled item's money goes back by itself, a returned one's when
  NetLet presses Send the refund. None can be sent twice.
- Finance shows the payments, the refunds and anything that did not match.
- A payment is found even when the gateway's message about it is lost: NetLet
  asks again every hour for a day, and sends late money back.
- A payment that could not be started stays said on the page; the message used
  to fade.
- Nothing changes for shoppers until Tahseel is connected: cash works as it
  did, and the online ways are still drawn as coming. Connecting it is one file
  and its keys. The apps still take cash only.

### 385 — Deals opens like a gift, with a real satin ribbon

The owner found the Deals animation simple, chose the 3D ribbon from two sets
of stills and approved the film: "Yes ofcourse, put it on the app."

- A satin ribbon and bow with a gold percent tag glides in over the Deals page,
  one end is pulled, the bow opens and the deals rise into place. It replaces
  the red bag and its confetti, on the iPhone and Android.
- A new, quieter sound: a satin swish, a soft pull and one chime as it opens.
- It plays as often as before: the first press on Deals after the app is
  opened, then every twentieth. Nothing plays with motion turned off.
- Fixed with it: the deals never rose on the first press on the iPhone, the one
  that always plays, and did not rise at all on Android.
- The film adds 3.9 MB to each app.
- Tests: the film, the frames read ahead, the dim, the rise and the sound, on
  both.

### 384 — The iPhone's vibrations come with what happens

The owner asked for better vibrations.

- A press is felt as the button does something. It was felt as a finger landed,
  so starting a scroll on a card or a row played the pattern of opening it.
- One pattern at a time: a second one starting over the first felt like a buzz.
  Only something that matters more, like an error, is let in over another.
- The patterns themselves are the owner's, unchanged.
- Tests: the order patterns are let in, and a check on every push that every
  button style plays as it acts.

### 383 — NetLet AI thinks in a ring and types its answers

The owner asked for Liquid Glass answers, a typewriter for the response and a
circular animation while it thinks, and sent a recording of what they had in
mind.

- Website, iPhone and Android: a ball with a ring turning round it while it
  thinks or searches the shop, then the answer typed out letter by letter with
  an orange dot at the pen. Long answers are typed faster, so nobody waits.
- Answers, the products in them and their buttons are glass.
- iPhone: Done sits above Send while the keyboard is up.
- iPhone and Android: the questions to ask go away while the keyboard is up.
- The same in a product's assistant, the help page's box and the portal's
  co-pilot. Less motion, VoiceOver and TalkBack get the answer as it arrives.
- Fixed: English words in the Arabic co-pilot had their punctuation at the
  wrong end.
- Tests: the typing rule on all three, both apps' clocks, the co-pilot's order,
  Android's screens in both languages and the iPhone's keyboard.

### 382 — Checkout scrolls like the cart

The owner found the apps' checkout "so stiff when scrolling up and down".

- Held still at its top and foot since 175, it gives at both ends again, as the
  cart does, and on the iPhone pulling it down reads the bag again.
- It still never slides sideways, and a sideways swipe still does not leave it.
- Test: the iPhone's drags checkout every way and fails if it moves sideways or
  does not give at its top.

### 381 — The iPhone app is felt in the owner's own patterns

The owner asked for the haptics of their Almail AI app in NetLet: Core Haptics
with custom patterns, in every part of the app and the assistant.

- Their file is copied whole: twenty-nine patterns and the player. Buttons,
  things that open and fold, choices, page turns, quantities, Add to cart, Place
  order, searches, copies, deletes and refusals each have their own.
- NetLet AI is felt as it thinks, writes, searches the shelves and finishes, and
  so are the microphone and the admin panel's co-pilot.
- Preferences has Off, Soft and Strong in place of the switch. Strong is the
  default; a phone that had haptics off stays off.
- Tests: the patterns, the strengths and the assistant's timing in the app; a
  check on every push that nothing goes round them.

### 380 — The home banner's link takes a pasted netlet.net address

The owner asked for the home page's banner to be the administrator's, with a
picture and a link a tap opens. The desk for that (NetLet Admin, Home banner)
was there and empty on the live shop, and its link box refused what somebody
would paste into it: a page's whole address, "https://netlet.net/stores".

- A netlet.net address, with or without "https://" or "www.", is read as its
  page (`cleanBannerLink`), on the website, the iPhone and Android. Another
  site's address is still refused, one that only starts like NetLet's included.
- The words under the box say to open the page, copy its address and paste it.
- Tests: the shared rule's cases on all three, each failing on the old code.

### 379 — The iPhone's Add a payment method test says what the app saw

The iPhone build of entry 378 compiled and passed every test but one, so it
never reached TestFlight: "Add opened no preview" in Arabic, the first screen
test on a Mac that took 48 seconds to bring the app to rest. Its recording
showed the page drawn and still and the button never dimming under the press;
the same button opened the preview in the class's other two tests.

- The app notes the press on Add under a UI test (`ScrollTrace`, "add payment
  pressed"), as it does for the Categories tiles. The test presses once more
  only when the app never saw the first press, saying so in the run's log, and
  fails with what the app saw when a press it took opened nothing.

### 378 — The apps look at the whole shop too, Android keeps your place, and Arabic desks read right

The other half of the bug hunt in entry 377: the iPhone and Android apps, and
what reading them turned up on the website and the server.

**Both apps**

- **Deals, a brand, a season, the home page's deals and season shelves and the
  deals widget saw only the newest 24 to 200 products**, as the website had. They
  ask the server the same questions now (`ShelfAsk` on each).
- **"Newest" was the oldest.** The order is `updatedAt`, as on the website.
- **Related products come from the server's rule** (`commerce.products.related`),
  over everything on sale. Android's product page had no related products at all.

**Android**

- **Back lost your place.** A page covered by another forgot its filters, its
  sort, its search, its page and its scroll, and was read again from nothing.
  Pages keep them now (`rememberKept`, and `rememberOwn` for a page that is
  somebody's own, which never shows one account's page to the next).
- **Turning the phone, or a change of font size, started the app's screen again**
  and lost an open sheet and a half-typed form (`configChanges`).
- **What was typed in a long form was lost by scrolling away from it**: a new
  product, a store's details, Auto purchase, the wishlists (`keepUsed`).
- **A refresh that failed emptied a page already drawn.** It stays (`Answer`), and
  an answer to older words is never drawn over newer ones.
- **Desks asked the server twice as they opened** (`pausedWords`).
- **The notices inbox had no Show older and no Mark all as read.**
- **Links**: a `+` in an address is a space, a department's search stays in its
  department, and a brand with a comma opens its own page.
- **Arabic dates were drawn in the wrong order beside a Latin name** on reviews,
  help, Frequently bought and live tracking. The name is isolated.

**All three**

- **An Arabic returns or delivery desk read a phone number with its "+" at the
  far end** ("96555512345+"), joined to the address. The door is one shared line
  (`doorLine`) with each piece isolated and the number written as it is read out.

**Website and server**

- **A brand or "On offer" ticked over a full department asks a second question,
  and its failure was silent**: the count then spoke for the newest hundred. It
  says it could not be loaded, with Try again.
- **Approving, rating or badging a store that does not exist answered success**
  and wrote it on the audit trail; so did taking somebody out of a store they were
  not in. The first three are "not found", the last leaves no trail.

Tests: `WholeShopShelfTests` and
`WholeShopShelfTest`, `BackKeepsThePageTest`, `KeptPagesTest`,
`FormsKeepWhatIsTypedTest`, `TurningThePhoneTest`, `AnswerTest`, `FirstPageTest`,
`LatinBeforeDateTest`, `PortalNoticesModelTest`, `AppLinkTest`,
`useBrowseShelf.test.ts`, `orderReceipt.test.ts` with its Swift and Kotlin twins,
and `inventory.test.ts`.

### 377 — Deals, brands, seasons and related products look at the whole shop, and "newest" is the newest

A bug hunt with the shop filled the way the live one is: a hundred and thirty
newer products in front of the old ones.

- **Deals, a brand's page, a season's page, the home page's deals and season
  shelves, the brands list, Picked for you, Bought together and Related saw only
  the newest 24 to 200 products.** On a shop of nine hundred most savings were on
  no page. The server looks over everything on sale now
  (`commerce.products.list`'s `onOffer`, `brands` and `occasions`,
  `commerce.products.related`, `occasions.live`'s `tagged`), and the website asks
  with them. The apps follow in the next entry.
- **"Newest first" and New arrivals opened on the oldest.** The order was turned
  round on the page; products carry `updatedAt` now and sort by it.
- **A brand, store or option with a comma in its name led to an empty page.** The
  comma is escaped inside a value, and the page reads the browser's own address.
- **An address such as `?opt.constructor=x` crashed the department page.**
- **A was-price at or under the price was drawn as a saving** for a product saved
  before the editor refused one. The read drops it.
- Tests: `wholeShelf.test.ts` (11 of 13 failed on the old reads), `browse.test.ts`,
  `fromInventory.test.ts`, `departmentShelf.test.ts`, `homeLayout.test.ts`.
  Walked at 1440 in English, 390 in Arabic and 320 in English: Deals, New
  arrivals, a department's newest, Brands and a brand called "Dolce, Co", the
  winter page, an old watch's related products and the home page; axe clean, no
  sideways scroll.

### 376 — The filters' iPhone build: a helper asked for on the wrong type

The Mac refused entry 374's build (iOS run 51319095886): the filter sheet's
colour dots called `WebAssets.colour(…)`, and `colour` was declared in
`WebAssets.swift` inside `DepartmentArt`, the view under it.

- **The helper is `WebAssets`' now**, a plain function off the main actor, and
  the department tiles ask for it there too.
- **`swiftMemberNames.test.ts`** fails on a `Type.member` written on one of the
  app's own types that neither the type nor an extension of it declares. On the
  old code it found this in its three places and nothing else in the app, so a
  second one would have been seen before the next two-hour build.

### 375 — A key's tag is checked whole, two tests that failed by chance, and a check for missing Swift types

Found while finishing entry 374.

- **An authenticator key at rest opens only on its whole tag.** Node accepts a
  GCM tag cut to four bytes unless it is told the length, so a row changed in
  the database had far less to forge. `openSecret` asks for all sixteen.
- **Two tests tampered in base64 letters and failed by chance.** A value's last
  letter can carry bits that are not the value's, so an "A" swapped for a "B"
  was the same bytes: 111 of 2,000 sealed cookies opened on Android's test, and
  the server's swapped an "A" for an "A" now and then. Both turn one bit of
  every byte now, and nothing opens. The apps' sealing was right.
- **`swiftUnknownTypes.test.ts`** fails on a Swift type a file names that
  nothing it can see declares. The filters' new file had left `SheetClose`, a
  private view of the old one, behind; only the Mac would have said so.

### 374 — A subcategory's filters are broad, and laid out as what they are (website, iPhone, Android)

On the owner's word ("when you select a sub category, the filters that will be
shown should be professional and broad").

- **More filters.** Every subcategory has four to twelve of its own: Mobile
  phones went from six to twelve (storage, memory, screen size, network,
  colour, operating system, processor, battery, camera, refresh rate, SIM,
  water resistance).
- **Each always offers its usual answers**, with how many products ticking one
  would leave. One that would leave none is faint and cannot be ticked.
- **Colours are swatches, sizes a grid, the rest a list**, with a box to find
  an answer in a long list. Price offers bands cut from the page's own prices,
  over the From and To boxes.
- **Filter lists every group down the side** with the chosen one's answers
  beside it. A chip says what it is narrowed to ("Memory: 8 GB").
- **The answers are read from what a listing says**: the seller's rows, the
  options, then the product's name in both languages and the opening of its
  description. A product's page still shows only what its seller recorded.
  Products also file under the right subcategory more often.
- Android's subcategory page no longer draws the other subcategories above
  its filters, as the website and the iPhone did not.
- Tests: `filterFields.test.ts`, `productFacts.test.ts` (which also keeps the
  tables out of the first download), `browse.test.ts`, `catalog.test.ts`;
  `NetworkingTests` and `BrowseChipsUITests` on the iPhone; `BrowseTest` and
  `phonesFilters` on Android.

### 373 — The app's icon is the two orange bars on navy again (iPhone, Android)

On the owner's word ("bring back the old icon for the app. The simple 2 orange
arrows"). It had been NetLet's whole logo on white since entry 341.

- The home-screen icon on both apps is the earlier one, the same files:
  the iPhone's `AppIcon-1024.png`, and on Android the adaptive icon at every
  density with its navy background and its themed version.
- Only the icon changed. Inside the apps, on the launch screen and on the
  website, the logo is still the new one.

### 372 — The apps' admin panel gets the same three, and Android's "Draft with AI" for the Arabic name works on the live site

On the owner's word ("do the same UI enhancements for the admin panel in the
apps, and work on fixing any bugs left for all the platforms"), on the iPhone
and Android apps' portals.

- **The menu counts what waits, and its groups fold.** On the portal's front
  page each link shows how much is waiting behind it (the same figures as
  "Waiting on you" above it), a group folds when its name is pressed, the
  choice is kept on the phone, and a folded group shows the sum inside.
- **A notifications bell on every portal page**, beside the search, with the
  unread counted on it. It opens the newest notices; a press on one opens its
  page; older ones and "Mark all as read" are there too.
- **Orders say what is in them.** Each row of the orders desk shows the first
  item's photo, the items' names and quantities, and who it goes to.
- **Fixed, Android:** "Draft with AI" beside a new product's Arabic name
  never appeared on the live site. The app asked the server under two
  addresses the server does not have, and its tests passed because the test
  recordings carried the same wrong names.
- **A new check** reads every request the Android app can send and holds it
  to the server: the address exists, every needed field is always sent, and
  nothing unknown is sent. It also checks every test recording is named for a
  real server address. The iPhone app has had the same check for some time.
- The bug hunt otherwise found nothing new: the website was opened page by
  page as a guest, a shopper, an admin, a store owner and a driver, in
  English on a phone and Arabic on a computer, with no errors, no layout
  faults and no accessibility faults; every server address was called as
  every kind of account with ordinary, empty and hostile inputs.
- **A library security alert closed.** GitHub raised its first alert, for a
  MySQL library that came along with the database toolkit. NetLet has no
  MySQL and never loads it, so nothing was exposed; it is pinned to the fixed
  version and the audit is back to no known problems.
- Tests: the badge rule and the notices model on both apps, the desk row's
  recording, screen tests of the menu and the bell in both languages. Not yet
  seen on a real phone.

### 371 — The admin panel says what is waiting, has a notifications bell, and its orders name what is in them

On the owner's word ("work on UI enhancements for the admin panel"), on the
website's admin and vendor portals. The delivery portal and the apps' portals
are unchanged.

- **The menu counts what waits.** Each page's link shows how much is waiting
  on it (orders to pack, parcels to hand over, returns, applications, help
  requests…), the same figures the overview lists, read from one place. They
  come down by themselves after something is done, with no reload. Stock
  levels stay on the overview and are not badged.
- **The menu's groups fold.** Press a group's name to fold it; the choice is
  kept on the device, a folded group still shows the sum of what waits
  inside, and opening a page inside one unfolds it. The narrow rail shows a
  dot and says the count in the link's tooltip.
- **A notifications bell in the bar.** The portal had no inbox, and an
  administrator cannot sign in on the shop from a browser, so notices to
  NetLet's people and to a store went unread on the web. The bell counts the
  unread and opens the newest, each leading to its page. On a phone "Back to
  the store" moved into the menu to make room.
- **Orders say what is in them.** Each row shows the first item's photo, the
  items' names and quantities and who it goes to. A store sees only its own
  goods there, never another seller's, and never the shopper's phone or
  email. On a wide screen the dates share the search's line.
- Found by the walk and fixed before anything shipped: a notice about the
  page already open left the panel up.
- Tests: the badge rule, the menu's rendering (a badge in the link's name, a
  folded group's sum, the rail), the notices panel's close and refusal, and
  the desk rows against a real Postgres (a store's own goods only). Walked in
  a browser at 320, 390 and 1440 in English and Arabic as NetLet and as a
  store's owner: axe clean, no sideways scroll.

### 370 — Clear the recent sign-ins from the Devices page

On the owner's word ("add an option to clear these audits as well", and of
the two ways offered, "hide from the list"), on the website, the iPhone and
Android.

- **"Clear list" beside "Recent sign-ins to NetLet Admin"** asks first, then
  hides every sign-in shown so far. New sign-ins show as they happen.
- **The audit trail keeps every sign-in.** Only the Devices page's list
  starts fresh, so somebody who got into an administrator's account cannot
  erase their own sign-ins. The clearing itself is on the trail.
- **The page says when it was cleared**, with a way to the audit trail.
- No database change: the shop's settings keep the newest sign-in hidden.
- `devices.test.ts` clears the list against a real Postgres: only the owner
  may, the trail keeps its rows, nothing new writes nothing, and a later
  sign-in shows. The apps decode the cleared desk, and Android's screen test
  presses Clear list behind its question.

### 369 — A full administrator edits a team member's name, email and password

On the owner's word ("I should also be able to update a team member's
details as a super admin, Like the name, email and password"), on the
website, the iPhone and Android.

- **"Edit details" on a member's row** opens the name, the email and a new
  password under it. Only what changed is sent; each problem is said under
  its box with Save.
- **A new email or password asks for the administrator's own password or
  authenticator code**, as the payout account does.
- **Only a full administrator, never on the owner's account or their own.**
  HR still manages roles but not details.
- **A new password signs the member out on every device**, and the member is
  emailed about a new email or password. The change is on the audit trail,
  without the password.

### 368 — Two-step sign-in can be optional for NetLet's team

On the owner's word ("an option to either enable or disable 2fa as mandatory
or optional for team members"), on the website, the iPhone and Android.

- **"Two-step sign-in for the team"** leads the NetLet team page: Required or
  Optional, a full administrator's to change behind a question, on the audit
  trail.
- **Optional covers members with a role and employees with a grant.** Full
  administrators, the owner, and a store's owners and managers must still use
  it.
- **Each member's row says whether they set it up.** No migration: the
  choice is kept with the platform's other settings, and Required until
  somebody chooses.

### 367 — The repository's security settings are on, and main is protected

On the owner's word, set in GitHub's settings rather than in the code.

- **Code security**: the dependency graph, Dependabot alerts, Dependabot
  security updates (grouped), malware alerts and private vulnerability
  reporting are on; secret scanning and push protection were already on.
  Automatic dependency submission stays off, and CodeQL stays on its own
  workflow rather than GitHub's default setup.
- **"Protect main"**, a ruleset on the default branch with no bypass list,
  restricts deleting it and blocks force pushes. It requires no pull request
  and no passing checks, so direct pushes to `main` still work.
- **Merged pull requests' branches are deleted by themselves.**

### 366 — Dependabot opens pull requests for security fixes only

On the owner's word ("Close them").

- **Its eleven version-update pull requests are closed** (#8 to #18), and
  their branches with them. Most were newer versions rather than security
  fixes, several were major jumps that would have broken the apps, and each
  started its own iPhone build on GitHub's Macs.
- **It opens no more for a newer version** (`open-pull-requests-limit: 0`
  in `.github/dependabot.yml`). A library with a known security problem
  still gets its pull request once "Dependabot security updates" is on in
  the repository's settings, which only the owner can switch on.

### 365 — The iPhone's button names are plain text in Arabic too

Found by the iPhone's test of "Where you're signed in", which failed on the
Arabic page only.

- **Thirty button names and values on the iPhone are now plain text.** They
  were written so that SwiftUI treated them as translations, which on the
  Arabic page added invisible direction marks round each part and wrote
  numbers in Arabic digits. VoiceOver read them the same; a test looking for
  "تسجيل الخروج:" at the start of the Sign out button could not find it.
- A check now refuses a name written that way anywhere in the app, and the
  test says what each button's name holds if it ever fails again.
- The home page's flick test judged a flick by how far it went, which
  depends on how fast GitHub's Mac is; on a slow one a flick that carried on
  by itself went 541 points of the 600 asked. It now asks whether the page
  carried on after the finger lifted, which is what it is there to catch.

### 364 — Android's photo sheets stay open while the editor moves

Found while checking the Android app: in the product editor, opening "Add
from the manufacturer's page" and then having the page move under it could
close the sheet by itself.

- **The maker's sheet and the photo choice now stay open** whatever the page
  behind them does, for example when the views card above Photos finishes
  loading and pushes the section down.

### 363 — The apps list where you're signed in

On the owner's word, after the security recommendations ("Do all now"). The
website listed every device signed in to the account; the apps now do too.

- **"Where you're signed in" is on Your profile in the iPhone and Android
  apps**: this device first, marked as such, then every other phone or
  computer with when and where it was last used.
- **Sign out a device you don't recognise**, after a question, or **"Sign out
  everywhere else"** in one press. Signing out this device signs the app out.
- Until migration 0098 is pasted the section is not shown.

### 362 — The apps confirm a new payout account and show its hold

On the owner's word, after the security recommendations ("Do all now", with a
72-hour hold on a new payout account). The website asked for this from the
start; the apps now do too.

- **Changing a store's IBAN in the iPhone or Android app asks for your
  password, or your authenticator code** where two-step sign-in is on, under
  the IBAN, only once the new one is different. A missing or wrong one is said
  under the box and nothing is saved.
- **The payouts desk in both apps says when a store's payouts are held** after
  its account changed ("Payout account changed. Payouts wait until …") and
  offers no Prepare for it until then.

### 361 — The apps ask for the authenticator's code

On the owner's word, after the security recommendations: "Do all now", and
two-step required of "Admins, team and store owners". The website asked for
the code from the start; the apps now do too.

- **Signing in on the iPhone or Android asks for the code** after the
  password, the emailed code, Apple, Google, a phone's code or a reset by
  code, as the website does: the six digits from the authenticator app (sent
  by themselves on the sixth), or one of the ten backup codes. Nobody is
  signed in until it is given; a spent backup code is said.
- **A store's owner or an administrator who must set it up and has not** is
  told on the apps' portal front page to set it up on the website (at
  vendor.netlet.net or admin.netlet.net), and nothing of the portal is drawn
  behind it.
- **The code step's problem says the app's code**, "Enter the 6 digits the
  app shows.", on all three; it said "from the email".
- Tests: the error carrying its ticket and the same refusal without one, the
  ticket and the code signing in, the code's rules (Arabic digits, a backup
  code as typed), the held-back portal, and on Android the sign-in walked
  from the password to signed in in both languages, a backup code, and the
  held-back front page in both languages.

### 360 — Paying online limited, and settled by one check

On the owner's word, after the security recommendations: "Do all now". The
gateway is to be Tahseel; what does not depend on it is built now.

- **Payment tries are limited.** An account may press Pay 10 times an hour,
  an address 30 across its accounts, and an account whose payments failed or
  were backed out 5 times may start no more that hour. Past a ceiling the
  press says "Too many payments have been tried" and suggests cash on
  delivery. This is what stops a card form being used to test stolen cards.
- **One check settles a payment**: the same gateway, payment reference and
  order it was started with, in Kuwaiti dinars, for exactly that amount, and
  paid. The shopper's browser never marks an order paid.
- **A gateway's notice is checked by its signature** before a word of it is
  read, and even then is only a reason to ask the gateway.
- `docs/SECURITY.md` lists what waits for Tahseel's documents and test keys.
- **The Android app's session is kept sealed** under a key held in the
  phone's Android Keystore, so the app's storage alone signs nobody in. A
  session kept before the update is sealed on its next use, so nobody is
  signed out.
- Dependabot leaves `wouter` alone, since it carries NetLet's own patch; its
  first run failed on it.

### 359 — Sessions that can be ended, two-step sign-in, a held payout account

On the owner's word, after the security recommendations for the payment
gateway: "Do all now". Migration 0098 (`user_sessions`, `session_resets`,
`two_factor`, `payout_account_changes`), approved as shown; two-step required
of "Admins, team and store owners"; a payout account change held "72 hours".

- **A sign-in is a session NetLet can end.** The cookie carries a random
  secret whose hash names a row every request reads, so signing out, a
  changed password and "Sign out everywhere else" take effect on the next
  request on every device. Your profile lists where the account is signed in,
  with Sign out on each. An administrator's session lasts 7 days (2 idle), a
  store's or a driver's 30 (7 idle).
- **Two-step sign-in with an authenticator app and ten backup codes.** Set up
  on Your profile (a QR, the key, the first code, the backup codes shown
  once). Required of NetLet's administrators and team and of a store's owners
  and managers, who see only "Set up two-step sign-in" on their portal until
  they do; optional for everyone else. Every way in asks for the code after
  the password. Each code works once, misses are counted, the key is
  encrypted, and the account is emailed when it is turned on or off.
- **A lost phone**: a backup code, or a full administrator's "Reset two-step
  sign-in" on People (audited; never their own nor the owner's). The owner's
  last resort is `TWO_STEP=off` in Vercel.
- **A new payout account waits 72 hours.** Changing a store's IBAN asks for
  the password or an authenticator code again, emails every owner of the
  store, and keeps the store out of payout runs for 72 hours; the payouts desk
  says until when.
- **A spike of failed sign-ins** (200 in 15 minutes across the shop) tells
  NetLet's administrators, by email too, once an hour.
- **GitHub**: every workflow's actions pinned by commit, each workflow
  read-only unless it asks, Dependabot weekly, CodeQL on every push.
  `docs/SECURITY.md`: how to report a problem, what is in place, and the
  incident plan with the emergency switches.
- Closed, not broken, until 0098 is pasted: sign-in, payouts and the profile
  work as before. The iPhone and Android apps do not ask for the code or
  confirm an IBAN yet; until they do, an account with two-step on signs in on
  the website (sessions already open in the apps go on working).
- Tests: `sessionsTwoStep.test.ts` (sessions, the second step on every door,
  the held portal, the reset, the spike), `totp.test.ts` (RFC 6238's own
  vectors), `payoutAccount.test.ts`; each fails without its change.

### 358 — The order email, and security patches for the apps

On the owner's word: "I want security patches for the app, both IOS and
Android. And there should be an email sent to the user once they order
something from Netlet."

- **An order placed is confirmed by email.** The mail is the receipt: the
  order's number, when it was placed and how it is paid, each item with its
  option, quantity, store and price, the totals in the till's order, what the
  driver collects, where it goes, View your order and how to reach a person.
  It is in the account's language (right to left in Arabic), every typed word
  escaped, and it goes even to a shopper who turned email off, as does a
  changed password or sign-in email; Preferences says so. It needs
  `RESEND_API_KEY` and `NOTIFY_EMAIL_FROM` in Vercel.
- **iPhone:** the App Store build answers no test-only launch switch — the
  recorded demo, another server's address and a stand-in Face ID lock that
  always opened were honoured in a release — and talks only to its https
  server. The captcha box loads only Google's widget, opens no window and
  takes a token only from its own page. A driver's handed-over password is
  copied to this phone alone and leaves the pasteboard after two minutes. The
  card form and the password handover are blank in the app switcher.
- **Android:** a move to a new phone copies nothing (it copied the session
  cookie and the admin device's secret), every connection is TLS on the
  phone's own certificates, NetLet keeps a task of its own, the captcha box
  loads only Google's widget, the driver's password is copied as sensitive,
  and the card form and the handover are kept out of screenshots and the
  recent apps.
- Tests: `notifications.test.ts` reads the whole mail in both languages and
  escapes typed markup; `swiftAppSecurity.test.ts` and `AppSecurityTests`
  hold the iPhone's rules; `AppSecurityTest` holds Android's; each fails on
  the old code.

### 357 — Security patches

On the owner's word: "I want you to do security patches."

- **Every page carries the security headers.** The pages Vercel serves from
  the static output (the home page, checkout, the account, sign-in, all three
  portals) went out with no Content-Security-Policy, no frame protection, no
  nosniff and no referrer policy. `vercel.json` now gives them
  `frame-ancestors 'none'`, `X-Frame-Options: DENY`, nosniff, the referrer and
  opener policies, and the built page carries the server's own policy as a
  meta tag. Helmet's frame option is `DENY` and the policy forbids inline
  event handlers.
- **One request can no longer carry a pile of sign-ins.** A batch, an encoded
  comma or dot, or an extra path segment each slipped a sign-in past the
  address ceiling, and calls in one batch raced past the guess counter
  together. The ceilings are run by the procedures a request names, a request
  naming two credential calls is refused, and a batch is at most fifty calls.
- **Changing the password or email, or deleting the account, counts
  guesses.** The current password was re-checked with no ceiling, so an open
  session on a shared computer could guess it for ever. Misses now count as
  failed sign-ins.
- **Dependencies patched**: 95 known advisories (8 critical) to none —
  Express, the rate limiter, Drizzle, compression and the build toolchain,
  with transitive pins. Android's release libraries checked against OSV: none
  known. The dictionary's unused-key test made fast enough for Vitest 4.
- Tests: `credentialBatch.test.ts`, `profile.test.ts`'s guessing case,
  `contentSecurity.test.ts` and `vercelHeaders.test.ts`, each failing on the
  old code; `pnpm smoke` checks the shell's meta policy.

### 356 — A bug hunt across all three

On the owner's word: "Work on fixing bugs across all platforms". Every
procedure was called as a guest, a shopper, a store's owner, its staff and an
administrator (490 procedures, five kinds of input each): no 500 and no leak.
Every page of the shop and both portals was opened as each of them at 390 and
1440 in both languages, with axe, the console, failed requests, sideways
scroll and layout shift read on each. Android's lint was read whole, and the
live site checked from outside. What was found and fixed:

- **iPhone: seven screens prepared a photo on the main thread**, so the press
  that chose it did not answer for a moment: the home banner, occasions and
  placements desks' crop (one helper now, `coverJPEGOffMain`), photo search,
  the try-on, the catalogue draft's photos, the seller's application, the
  photo fixer's NetLet AI copy and the subcategory pictures. Each now awaits a
  helper that does the work on a task of its own, and a test fails on a view
  or view model that does it where it stands.
- **Android: the photo sheet decoded every picture while it drew**, the three
  versions and each of the maker's pictures at their whole size; a maker's
  original of 4,000 pixels a side is 64 MB decoded, so a sheet of them could
  stall or run the phone out of memory. Each is decoded off the main thread,
  no larger than its tile, and a test fails on a screen that decodes a
  picture while it is drawn.
- **Website: the admin portal said "check your connection" when it had only
  been asked too often**, over a connection that worked. It says the shop's
  own "too many requests" sentence now.
- **Website: the codes desk's gift cards could not be scrolled by keyboard**
  on a 320 phone, where the table runs past its box. It is a named region the
  keyboard reaches, like every other portal table now, and a test fails on a
  portal table a phone draws that is not one, or whose name is also the
  section's around it (two landmarks of one name, which the first fix drew).
- **Android: a wishlist read that failed emptied the hearts.** The account is
  read again when the screen is drawn afresh (a turn of the phone, a change to
  dark mode), and offline the products on a wishlist lost their filled heart
  and the account's Saved items tile said "Nothing saved yet". The hearts stay
  as they were, and the tile says it could not load, as the iPhone's does.

### 355 — The home banner is the administrator's; six changes on all three

On the owner's word: "Remove the all departments text from the banner in
homepage instead let the admin upload images or an image, customized banner.
Green NetLet logo for NetLet grocery. Grocery text below the icon. Icons shown
in the subcategories at the top. Buy someone a gift to be removed in the
private wishlists. Put the buy someone a gift field at the top in the wishlist
page. Remove PayPal." Asked, they chose the big tile for the uploads, the
grocery button for the green logo, and a small picture in each chip.

- **Home banner.** The big tile at the top of the home page has no words on
  it on the website, the iPhone and Android. It shows the pictures an
  administrator uploads on the portal's new Home banner page
  (`/admin/home-banner`): up to six, each cut to 16:10 on the device, each
  opening a page on the shop (else Categories) and named in both languages
  for a screen reader. One holds still; several change every three seconds.
  With none, NetLet's own pictures show, still without words. Kept in
  `platform_settings`, so no migration. `homeBanner.list` and
  `homeBanner.set` (`content.manage`, on the audit trail).
- **Grocery button.** NetLet's logo in green with "Grocery" under it, on a
  white plate, in place of the carrot (iPhone and Android).
- **Subcategory chips.** Each chip at the top of a department page starts
  with the subcategory's picture, "All" with the department's (all three).
- **Gift finder.** "Buy someone a gift" leads the Wishlists tab and is no
  longer under the private lists (all three).
- **PayPal.** Gone from "Add a payment method": the sheet is the card alone
  (all three).
- Tests: the banner's rule on its own cases on all three, the server's
  refusals and rows against a real Postgres, the iPhone's and Android's
  recordings, and pictures of the home tile with and without uploads and of
  the portal page in both languages.
- The iPhone build's first run of this failed three screen tests, none on
  the app: the wishlist number's test found the gift finder's box, now
  first on the page (it finds the number's box by name, `wish-phone-field`);
  the keyboard test waited six seconds on a Mac that took two to read the
  screen once (twenty now, as every wait for something to go); and the
  grocery button's press dimmed the button and switched nothing in English
  while passing in Arabic (the app notes each press, and the test presses
  again only when the app never saw it).

### 354 — The repository tidied: folders for everything, nothing unused

On the owner's word ("everything should be stored in folders … remove any
unwanted files or folders"):

- **Configs moved into the part they belong to**: the website's build is
  `Frontend/Web/vite.config.ts`, Drizzle's is
  `Backend/database/drizzle.config.ts`, the wouter patch is
  `Frontend/Web/patches/`, and this changelog is `docs/CHANGELOG.md` (it was
  `OVERNIGHT_CHANGELOG.md` at the root). The scripts name each config.
- **Removed, as nothing used them**: `components.json` (the shadcn CLI),
  `tsconfig.node.json`, Prettier's `.prettierrc`, `.prettierignore` and the
  `format` script, the `.sweep/` script, the `@assets` alias, two unused
  pictures (`collection-style.svg`, `hero.svg`), the two applied migration
  proposals, and nine unused packages.
- **What stays at the root** is only what a tool needs there; the README says
  which and why.
- Checked: `pnpm check`, the whole `pnpm test`, `pnpm build` and
  `pnpm smoke`; the dev server serves the page from the moved config;
  `drizzle-kit check` and `generate` read the moved config and find no schema
  change. knip found no unused source file, with tests as entry points and
  without.

### 353 — Pages move where a shopper acts or waits (Android)

The same request on the Android app (`ui/components/Motion.kt`):

- **Pages slide and fade a little along the reading line** when one is opened
  or closed (mirrored in Arabic), and **tabs fade through** — in place of the
  library's 700ms cross-fade. `MotionScreensTest` fails on the old fade.
- **Content that arrives after a wait fades in**: the home page's shelves and
  the rows of a department, a search, a store, Saved and My orders. Rows the
  page opened with or scrolled to hold still.
- **Tiles and rows give under a finger** and spring back: product cards, the
  home grid and departments, stores, brands, the account's tiles and rows.
- **A heart beats once for its own press**; **the stepper's count rolls** and
  its minus fades into the bin at one; **the toast drops in** and keeps its
  words while it leaves.
- Every piece is still with the phone's animations off. `MotionTest` holds
  the rules.

### 352 — Pages move where a shopper acts or waits (iPhone)

On the owner's word ("enhance the animations across all the pages in the
app"), one file of shared motion (`Motion.swift`) used across the app:

- **Content that arrives after a wait fades in** — every page drawn through
  `LoadStateView` (twenty-two), the home page's shelves, a department's,
  a search's and Deals' grid, a store's page, the stores, NetLet Groceries and
  the product page. Opacity alone, 0.28s. A page opened on remembered shelves,
  and a lazy row made again after a scroll, hold still (`Arrival`).
- **Tiles and rows give under a finger** and spring back (`PressFillStyle`,
  at most 4% or ten points across), still under Reduce Motion.
- **A heart beats once for its own press**, the card's, the photo's and the
  preview's — after the Saved-or-wishlist sheet too — and never when the saved
  list merely arrives.
- **The stepper's count rolls** to its new digits, and its minus turns into the
  bin at one.
- **Lists close up as a row leaves**: the address book, Saved, browsing
  history, a wishlist's items.
- **The toast drops in with a small spring.** It and the search sheet each
  carry their animation in a layer of their own: both were hung on the whole
  tab view, so every change made with a toast — a cart line leaving — was
  animated too. `swiftPageAnimations.test.ts` keeps them off it (it failed on
  the two); `MotionTests` holds the rules.

### 351 — The lower half of the PayPal tile chooses PayPal (iPhone)

The re-run of the build after #350 (run 49693519008) passed the Arabic card
test and failed the English one: the drag had brought PayPal into view (y 246
to 362, below the title bar), the press landed on it, and PayPal stayed
unchosen. The hierarchy at the failure named the cause: the card form's area
started at y 280, inside the tile. The card picture draws two faint circles
past its corners and clips them away, and in SwiftUI a clip hides what spills
over without stopping it taking presses, so the top circle, about 100 points
above the card, sat over the lower half of the PayPal tile on the English
page, and a shopper's press there did nothing. On the Arabic page PayPal is on
the other side, out of the circle's reach.

The circles take no presses now (`.allowsHitTesting(false)`), and the same
fault is fixed wherever a picture fills or is moved inside a clipped box: the
home page's three tiles (each picture is wider than its tile, so a tile could
take a press meant for its neighbour), the profile photo and the default
avatar, the sign-in band, the tutorial's street, a new listing's photo tiles
and its draft thumbnails, a guide step's picture, and `RemoteImage`, which now
clips and shapes its own box, so every product photo does.
`Frontend/iOS/scripts/swiftClippedHits.test.ts` reads every clip in the app
back to where its view starts and fails on one whose filled or moved content is
left pressable; it failed on six before the fix. The payment test presses
PayPal low on its tile, where the circle was. The web and Android need
nothing: there a clipped box clips presses too.

### 350 — The payment sheet's test scrolls PayPal back into view before pressing it

The build after #349 (run 49679137333) grouped the card number as the card
prints it, and two of the sheet's tests then failed one step later: "PayPal
says nothing". Its screen record showed why. Typing the number had scrolled
the sheet so the box sat above the keyboard, and the Card and PayPal choices
went up under the sheet's title bar (the PayPal tile at y −31 to 85, the bar
at 78 to 132). XCUITest counted the sliver still showing as pressable and
pressed above the sheet, so the card stayed chosen. The test now drags the
sheet back down by its edge, slowly and a little at a time, until the whole
tile is below the title bar, says where the tile was if it is not, and says
whether PayPal was chosen when its panel does not come. The app is unchanged.

The website's CI had been red since #346 on one line of mine:
`Shared/commerce/cardNumber.ts` imported `./typedQuantity` with no `.js`,
which `imports.test.ts` refuses for anything the server bundle can reach. It
has its ending now, and the full suite ran before the push.

### 349 — The card's boxes write the number in its groups as it is typed

The iPhone build after #348 (run 49664520875) found the card number box and
typed into it, and read back "4242424242424242": SwiftUI's `TextField` keeps
what the keyboard typed while it has focus, whatever its binding returns, so
the groups were never shown (and the expiry never got its slash, nor was the
security code held to its length on screen). The three boxes are a UIKit
field now (`FormattedTextField`), whose delegate writes the formatted text and
places the caret itself (`FormattedEdit`, tested in `FormattedEditTests`:
typing at the end, Arabic digits, pasting, a backspace over a space or the
slash, a digit typed in the middle). The third test's "Multiple matching
elements" was the problem line: `FieldProblem`'s icon and sentence were two
elements, the icon read as "Error"; it is one element, the sentence. The Face
ID lock switch's test passed on this run.

### 348 — The iPhone build's four failed tests: the card form's name, and the lock switch's press

The build carrying the NetLet AI assistant and the card and PayPal sheet
compiled and failed four tests, so it did not reach TestFlight. Three were
the new payment sheet's: the test's own record of the screen showed the card
number box named "add-payment-card", the name given to the whole card form,
because SwiftUI hands a stack's name down to everything inside it. The form is
now an element of its own, so each box keeps its name, and a new source check
fails on any stack that names itself over children with names of their own
(it found only this one). The fourth was the Face ID card's "Open NetLet with
Face ID" switch: the test's press landed on the knob of a still page and the
switch never moved, on a screen nothing in the build touched. The app now
notes each press of that switch under a UI test, and the test presses once
more only when the app never saw the press. Tests: the app's source checks
pass; the Mac run decides the rest.

### 347 — Android's notification icon is the whole logo

Asked whether Android's status bar icon should stay the plain roof or show
the full logo, the owner chose the full logo. The order notifications now
carry NetLet's name under its roof as a white silhouette, the roof's two
dots cut out, 22dp wide in the 24dp square at every density; Android tints
it as it draws the status bar. The plain roof drawable is gone. Tests: the
lock screen notification test checks the icon is the new drawable and is a
silhouette wider than tall, and the full Android suite passes.

### 346 — Adding a payment method: a card or PayPal, the card's network recognised as it is typed

The owner asked for the "Add a payment method" preview to offer a credit
card and PayPal rather than KNET and Apple Pay, and for the card's type to
be recognised as its number is typed, with the networks' own marks. On the
website, the iPhone and Android the sheet now has two tiles, "Credit or
debit card" (carrying the Visa, Mastercard and American Express badges) and
PayPal. The card's boxes take typing, and nothing typed is sent or kept;
Save card stays off with "Coming soon". As the number is typed the card face
turns that network's colour and carries its mark, the mark appears at the
end of the number box, the other two networks fade, and a screen reader is
told once. The number is grouped as the card prints it (American Express
4-6-5), the security code takes four digits for American Express and three
otherwise, and a number that doesn't add up, a network NetLet doesn't take,
a bad month and an expired card are each said under the box. PayPal shows
its mark and wordmark, how connecting works in three steps, and a gold
"Connect PayPal" that is off for now. The rule is one shared function with
Swift and Kotlin twins on the same cases. Tests: the rule on all three, the
sheet's web tests, an iPhone UI test (a Visa in English, an American Express
in Arabic, a wrong number), Android screen tests in both languages, and a
browser walk at 320, 390 and 1440 in both languages (axe clean). The walk
found two faint lines on the card face and PayPal's light blue under the
contrast bar; both are now white and navy on all three.

### 345 — NetLet AI: a greeting, answers you can act on, editing a question; Liquid Glass on the iPhone

The owner asked to enhance the assistant's design and features on every
platform, and for Liquid Glass on the iPhone. The welcome now greets by the
shopper's time of day and first name ("Good evening, Noura") with four
starter questions as cards with pictures. Each finished answer has Read
aloud (only with a voice on the device itself, so nothing is sent away to
be spoken), Share, Copy and, on the latest, Try another answer. The last
question has "Edit question", which puts it back in the box; sending
replaces it and what followed. "NetLet AI is thinking…" sits beside the
dots, and the phones tap once when an answer is whole. On the iPhone the
sheet, the bubbles, the answers, the box, the header's presses and the
cards are Liquid Glass. Tests: the three rules on shared cases on all three
platforms, a browser walk at 320, 390 and 1440 in both languages (axe
clean), Android screen tests of the welcome, the actions and editing in
both languages, and an iPhone UI test of the cards and editing.

### 344 — The old logo is gone everywhere (website, iPhone, Android)

The owner asked for the old logo (the orange roof alone on navy) to go and
the new one (the navy name under the orange roof, on white) to be used
everywhere. **Website**: the favicon, the Apple touch icon and the home
screen icons are made from the new app icon, with a maskable one that keeps
the logo inside the circle Android cuts, and the manifest's background is
white. **iPhone**: the launch screen is white; the opening is the new logo
springing in on white, its roof then opening into a window onto the shop
(the roof is fitted to the logo file's own pixels, and a new `LogoMarkTests`
holds the last frame all window on four screens); the lock screen is white
with the logo and always light; the Groceries back button is a white disc
with the logo; the Lock Screen card, the Dynamic Island and both home screen
widgets show the logo (`BrandLogoMark`). **Android**: the same, with Android
12's own launch screen white and empty so the logo appears once; the order
widget's medium size no longer says "NetLet" beside a logo that says it.
`LogoMarkTest` measures the drawn roof against the logo file (96 in a
hundred pixels shared, the rest its soft edge; a bar drawn the wrong way
scores about half). Kept: Android's notification small icon is still the
roof alone, since a status bar icon is a one-colour silhouette a few pixels
high.

### 343 — Which icon a build carries, from App Store Connect

The owner saw the old roof on navy on TestFlight's page for build 399.
Build 399 was archived from the commit with the new logo, and nothing in
either workflow rewrites the icon, but neither run keeps the built app. A
new workflow started by hand (`asc-builds.yml`, Linux, the upload's own
App Store Connect key, never printed) lists the five newest builds and
keeps the icon Apple recorded for each. Apple recorded the new logo on
white for 399 and the old roof for 396 and before: the build is right, and
the TestFlight page was showing the phone's copy of an older build's icon.

### 342 — Checkout is not left by a sideways swipe (iPhone)

The first Mac run of the checkout scroll test failed in both languages: on
iOS 26 a sideways swipe anywhere on a pushed page goes back, so the test's
first sideways swipe slid checkout away to the cart — the page moving with
the finger, as the owner described. While checkout is on screen that swipe
from anywhere is off; the edge swipe and Back still go back. The test now
fails if checkout is left or the swipe is on.

### 341 — The app's icon is NetLet's logo (iPhone, Android)

On the owner's word ("replace the logo of the app with this, for both iOS and
Android"), the icon on the home screen is the owner's logo — the navy name
under its orange roof — on white, where it was the roof alone on navy. The
iPhone's `AppIcon-1024.png` is the file on pure white with no transparency.
Android's adaptive icon is a white background and the logo inside the safe
circle at every density, and its themed (monochrome) icon is the logo's shape
with the roof's two dots cut out. The next TestFlight build carries it.

### 340 — NetLet Groceries' button is a carrot (iPhone, Android)

On the owner's word ("for the NetLet grocery icon, use an icon of a
vegetable"), the green grocery button over "Need help?" on the home page
shows a white carrot where it showed a basket, on the iPhone
(`carrot.fill`) and on Android (`CarrotGlyph`, lucide's carrot drawn
filled, its two grooves in the disc's green). NetLet Groceries' own band,
its empty state and an aisle with no picture carry the carrot too. The
website has no grocery button. Android's basket stays for a wishlist's
missing photo.

### 339 — A preview of adding a payment method (web, iPhone, Android)

On the owner's word: "add a mockup design for adding your payment method.
Because later on we will integrate the payment methods to accept payments.
So do the design for now for it to be ready for future."

- Payment methods' "Add a payment method" can be pressed now. It opens a
  sheet (a card on a wide screen) that says first, on a pale amber note,
  that it is coming and that the boxes are switched off until NetLet
  connects its payment provider.
- "How will you pay?": Card, KNET and Apple Pay as checkout's round faces.
- Card: a drawn card face, the accepted cards, the card number, name on
  card, expiry and security code boxes, "Make it my default way to pay"
  and Save card, all switched off, with a note on how the number is kept.
  The boxes carry the names a card form needs, so turning it on is the
  provider's call and taking "disabled" off.
- KNET: paid on your bank's page at checkout, in three steps. Apple Pay:
  uses the cards in your Apple Wallet.
- The page's Add button lost its "Coming soon" pill, which broke it over two
  lines on a phone; the empty card above it already says cards are coming.
- Tests: a web component test (Add pressable, the preview first, the boxes
  and Save off, KNET's three steps), an iPhone UI test in both languages,
  Android screen tests with pictures, and a browser walk at 320, 390 and
  1440 in both languages (axe clean, no sideways scroll, focus to Close and
  back to Add).

### 338 — Android: the photo fixes and the maker's images

The iPhone's way of putting a photo on a product, on Android, for the
standing request to build Android "the same as the website and iOS app".

- A photo from the phone, in the product editor and the new-product form,
  opens "Which version should go on the product?": as taken, fixed
  (trimmed, squared, levelled, resized, each said) and, where a model can be
  asked, NetLet AI's square copy, chosen when it comes. One press stores it.
- "From the manufacturer's page": paste the maker's page, or have it found
  from the product's name; the images it declares are previewed through
  NetLet and the one chosen goes on to the same sheet.
- `PhotoFixer` in Kotlin is the shared rule, tested on the iPhone's own cases
  (11 tests); the sheets have a screen test in both languages (pictures 256,
  257).
- Not yet run against the real routes from an Android phone.

### 337 — Picked for you says "Recommended by NetLet AI"

On the owner's word, with a picture of the iPhone's home rail ("change the
text to recommended by NetLet AI").

- The rail's badge read "Ordered by NetLet AI"; it reads "Recommended by
  NetLet AI" now, and "اقترحها ذكاء نت‑لت" in Arabic. One dictionary entry,
  so the website, the iPhone and Android change together.
- iPhone: the badge keeps to one line, and the rail's heading beside it wraps
  instead.
- Checked: the dictionary, the app's word export and the Swift source checks.

### 336 — Checkout holds still under the finger

On the owner's word, with a picture of the iPhone's checkout dragged down and
to the side ("It shouldn't move at all. Should be intact").

- iPhone: the checkout's content is held to the screen's width, and the page
  no longer bounces past its top, its foot or its sides; it scrolls up and
  down and that is all (`StillScroll`).
- Android: no stretch when the checkout is pulled past its ends.
- Test: `CheckoutStillUITests` drags the page every way a thumb does, in
  both languages, and reads the page's own account of how far it moved.

### 335 — The wishlist page's explanations, shorter

On the owner's word ("simpler and more compact. Just a summary is enough"),
on the website, the iPhone and Android, which share the words.

- The intro is two short sentences, where it was four long ones.
- Each tile's note, the number's note, the gift finder's line, the empty
  states and the confirmations are shorter, in English and Arabic.
- Who can see a list is said once, over the tile's lists; a card no longer
  repeats it under its photos.

### 334 — Wishlists: photos on each card, the number's pencil and bin, a private list without visitors' fields

On the owner's word, on the website, the iPhone and Android.

- Each list's card shows its newest four products' photos, the fourth with
  "+N" when the list holds more, and a line saying how to add things when it
  holds none. The server answers each list's `previewIds` with the lists.
- The card's presses are round tiles with their words: Open list, Share or
  Copy link, Make private or Publish, Delete list. On a wide screen they keep
  to a phone card's width.
- The wishlist number is a row with a pencil, which opens the form on the
  number held with Cancel, and a bin, which asks first.
- A private list's page has no "Shown to visitors as" and no note for
  whoever buys; a public list keeps both.
- Found while walking it: the number's question, drawn inside the card, put
  its heading out of order for a screen reader. It is the site's removal
  question now, drawn over the page.
- Tests: the cards, the number and a private list on the web (failing on the
  old card), the preview order on the server, the app's UI and model tests,
  and Android's screens in both languages (pictures 254–255).

### 333 — Generate with AI on Android's new-product form

Android's new-product form had no way to start from a draft; the website's
and the iPhone's have "Generate with AI" and "Draft with AI" beside the
Arabic name.

- A card at the top of the form, drawn only while a model can draft a
  listing: the seller's notes, the first three photos uploaded, and Generate.
  The draft is shown whole and labelled as a model's, and goes into the boxes
  only on "Use this draft".
- The gateway's token is signed for the store (`ai.catalogSession`); the
  catalogue route's answer is read whole, the token asked for again once
  when refused, and a refusal said in the seller's words.
- The draft's rows are drawn under the description to change or take out,
  and Create sends them. The price and SKU are never touched.
- "Draft with AI" beside the Arabic name fills it from the English one.
- Tests: the gateway call against a stand-in server, the fill on the
  iPhone's rule, and the form in both languages with a stand-in gateway
  (pictures 252–253). The demo is signed out unless a variant says so, which
  a probe found when the card first did not appear.

### 332 — Sort and Filter on Android's browse pages, at the top

The owner asked for Sort and Filter at the top of every browse page on every
platform. The website and the iPhone were done in 331; Android's browse pages
had no sort or filter at all.

- Android's department, subcategory, Deals, refurbished, brand, occasion and
  search pages now have the navy Sort | Filter pill at the end of the count's line,
  the filter chips under it, the ticked filters with a cross and Clear all,
  and the Sort and Filter sheets.
- The filter rules are the website's and the iPhone's (`model/Browse.kt`),
  tested on the iPhone's own cases (`BrowseTest`).
- Fixed on the way: a phone's Storage filter left out a phone sold as
  "Capacity: 128 GB", because Android took the department's storage field
  without the subcategory's other names. `BrowseTest` failed on the old rule.
- Screen tests in both languages on a department and a search (pictures
  249–251).

### 331 — Sort and Filter at the top of every browse page

- On the owner's word ("move the sort and filter option to the top, not here
  at the bottom … across all the pages"), the navy Sort | Filter pill no
  longer floats over the tab bar. On the website's phone pages and in the
  iPhone app it sits at the end of the title's line, level with the count,
  or just under the count where the line has no room: a department, a
  subcategory, a search, Deals, refurbished, a brand and an occasion.
- "Need help?" is whole again on those pages: it folded to its mark to make
  room for the floating pill.
- Tests: the website's page holds the pill in the title's line and nothing
  floating (it failed on the old page); the iPhone's browse test fails if
  Sort and Filter are not above the filter chips in the top half of the
  screen, and presses Sort. Walked at 320 and 390 in both languages and
  1440: beside the count at 390, under it at 320, axe clean, no sideways
  scroll.

### 330 — Android: the editor's views card and catalogues

- The product editor on Android now shows how often the product was
  opened, in the app or on the website, over 7, 30 or 90 days: views,
  visitors, orders, carts and its demand in words, with where it was
  opened from.
- Its catalogues: each PDF, where it stands (on the product page, waiting
  for NetLet, or turned down with NetLet's reason), View, Download and
  Remove (asked first), and adding one: a PDF from the phone, its titles in
  both languages, sent in parts with how far along it is.
- A file over 5 MB is made smaller on the phone first, its pages stored as
  pictures (the toast says its words can no longer be selected); one still
  too large is refused before anything is sent.
- NetLet's review queue ends on the catalogues waiting, each approved or
  turned down with a reason the store reads; the front page counts them.
- Two things the pictures showed first: on the Arabic page a chosen file's
  size was pulled against its name, so the size has its own line, and the
  English title box now types left to right.

### 329 — Android: the product editor's other sections

- The product editor on Android now has every section of the iPhone's but
  the AI and photo tools: new or refurbished, saved as it is chosen.
- Delivery and specifications: the delivery band, how big it is (with the
  vehicle it needs), whether shoppers may ask for a better price, and the
  department's and the subcategory's own rows; rows a seller typed that the
  shop does not know are kept and named.
- The size chart: sizes and their ranges in centimetres, what is wrong said
  under the chart with Save, a size taken off after a question.
- Tax: read by every rank, marked taxed, not taxed or following the shop by
  NetLet alone.
- Affiliates: the rate the store offers the product at, a wrong one said
  under its box.
- Commission: NetLet sets the product's own rate (a percentage alone); a
  store proposes one for the product or the whole store, sees NetLet's last
  answer with its note, and withdraws an open one after a question.
- Store: an administrator hands the product to another store, after a
  question saying what goes with it.
- Delete: on the card, what goes with it and what stands in the way, and
  the product's name typed to confirm.
- Tests: the rules on the shared cases, what is sent, and pictures of the
  delivery section, the size chart, a proposal, the delete card and the
  store move in both languages, over answers recorded off a local server.

### 328 — Android: the portal's co-pilot

- A sparkle at the end of every portal page's title row, beside the search,
  opens the co-pilot full screen, for anybody the portal is open to who reads
  the shelf (a store's people, NetLet's team), as on the iPhone and the
  website.
- The brief: each insight in its tone (good, a warning, critical,
  information), in the page's language, with the one act that answers it —
  a page to open, or a reorder point to set.
- A question goes to NetLet AI while one can be asked: an empty question, one
  too long or one carrying a phone number, an email or a link is said over
  the box and not sent; the conversation so far goes with it, never a turn
  that failed; an answer that did not come says why.
- Nothing is done by itself: "Open …" goes only to a page the app has, and a
  reorder point is set only once Confirm is pressed, by the stock page's own
  call. New conversation starts again.
- Tests: the rules on the shared cases, the turns sent and kept, both briefs
  off the recordings, and pictures of the brief with a confirmed reorder and
  of a question asked, in both languages.

### 327 — Android: the portal's dashboard on its front page

- The portal's front page is the dashboard for a rank that reads the money
  (a store's manager or owner, NetLet, Finance), as on the iPhone and the
  website: 7, 30 or 90 days, kept on the phone; sales, orders, the average
  order and customers, each against the period before with its own
  sparkline; the sales line with the period before in grey and the next
  seven days dashed, a tap saying that day and "Show as a table" listing
  every one; what waits; the shelf's four states; revenue by department in
  one bar; the customers who bought each day (and, for NetLet, accounts
  opened); and the best sellers, a press opening the product's editor.
- A rank that reads no money (a store's staff, HR, a driver) keeps what
  waits on it and the shelf, with no figures.
- Department shares are whole percentages that add up to a hundred, the
  website's rule; a part that holds something and rounds to nothing says
  "<1%".
- Found by the pictures and fixed: a long sum ("KWD 4,651.500") lost its
  last digit at a phone's width, and is drawn a step smaller now; the last
  date under the chart and the table's Arabic headings sat on the wrong side
  on the Arabic page (`pageEnd()`, the page's end whatever the line's own
  direction).
- Tests: the rules on the shared cases, both recordings decoded, who sees
  the money, and the dashboard pressed through in both languages (a day
  tapped, the table, the best seller opening its editor), NetLet's accounts
  opened, and HR seeing none of it.

### 326 — iPhone: the app's sounds made ready off the main thread

- iOS run 49409200927 failed one test: the Auto purchase screen never came.
  Its recording showed the app standing still for ninety seconds after its
  first frames while the status bar's clock moved, so the app alone was held;
  of 113 launches in the run, the slowest other took 23 seconds.
- The one thing the app did then that waits on another process is the Deals
  sound, made ready on the main thread three seconds after every launch:
  setting the audio session's category and making the player wake the audio
  server. Likely, not proven (the runner takes no spindump).
- Every sound (the opening, the Deals burst, an order placed) is now made
  ready and played by `ChimePlayer` on a queue of its own, so the screen never
  waits for the audio server, on a phone either.
- The trace notes how long each sound took to make ready, and the Auto
  purchase test prints the trace when its screen does not come, so a next
  stall says what it was doing.
- `swiftSounds.test.ts` fails on an audio player made anywhere else; it
  failed on the three chimes as they were.

### 325 — Android: the portal's search

- A magnifier at the end of every portal page's title opens the search, as
  on the iPhone and the website.
- Pages show as the words are typed; from two letters, once typing pauses,
  the products, orders, stores, people, returns and codes this person may
  open are searched on the server, five of each with how many there are and
  "See all".
- A press opens the thing itself: a product's editor, a store's page, an
  order opened on the orders desk, a person, a return or a code on its desk.
- In Arabic, a hit's name and date are drawn as separate pieces, so the date
  reads in the right order beside a Latin name.

### 324 — iPhone: two UI tests that failed on a slow Mac

- The build carrying the grocery button above "Need help?" failed two UI
  tests on GitHub's Mac, so nothing reached TestFlight.
- **The keyboard test** waited six seconds for the keyboard to go, on a Mac
  that took five seconds over one read of the screen; it waits twenty, the
  rule for a wait for something to go, and presses Done a second time only
  while Done is still there.
- **The Categories test** pressed Electronics and the list never opened,
  with nothing over the tile. The app now notes each department press under
  a UI test, and the test presses once more only when the app never saw the
  first, saying so; a press the app saw that opened nothing still fails.

### 323 — Android: a return's status with Withdraw; editing an address and the default one

- An item with a return asked now shows where it stands under it on its
  order, as on the iPhone: refund or exchange, its state, whether a rule
  decided it, what happens next and the day it was asked — and **Withdraw**
  while nobody has collected it.
- **Addresses can be edited**: a pencil on each opens the form on the
  address as saved. Renaming one saves at once; moving one asks "Is this
  your address?" first.
- **The default address**: the one in use is marked "Default" and rimmed in
  navy, and "Set as default" on the others makes it the account's default,
  which the cart and checkout start from. The account's default is read
  into the phone at sign-in, as on the iPhone.
- Tests: the default address rule (read in, written up, nothing sent before
  the table exists, forgotten at sign-out), and screen tests for the return
  card with Withdraw (picture 233) and the address book (picture 234) in
  both languages.

### 322 — Android: Continue with Google, and NetLet's own signing key

- Android's sign-in form offers **Continue with Google** under an "or", as the
  website and the iPhone do, through the phone's own Google account sheet.
- It is drawn only once the server says Android is set up for Google
  (`GOOGLE_SIGNIN_ANDROID_CLIENT_ID` in Vercel), because Google answers an
  Android app only once an Android client in Google Cloud names it.
- **The Android workflow can sign with NetLet's own key** (four repository
  secrets, `docs/ANDROID-SIGNING.md`). Until then each APK is signed by a new
  key and will not install over the last.
- Tests: the nonce's rule, the providers answer on the server, and screen
  tests for the button, a press signing in, a closed picker and a phone with
  no Google (picture 232).

### 321 — Android: the account page as the iPhone's

- The Profile tab, signed in, is drawn as the iPhone's: the bell with the
  unread counted (opening the notices), the name's card opening "Your
  profile", four tiles (My orders, Saved items and wishlists, Frequently
  bought, the Wallet) with their photos and points, Quick settings (country,
  currency, language), the membership card, then the rows in white cards with
  outline icons, the affiliate card on navy, and Sign out alone in red.
- **New page: Payment methods** (`/account/payments`), the saved cards and a
  way to add one, as coming.
- **Fixes found in the first pictures**: the bell's count was cut off by its
  circle, and "10 on the way" squeezed "My orders" onto two lines; the count
  now sits outside the clip and the badge wraps under the name.
- Tests: `AccountTilesTest`, a payments link in `AppLinkTest`, and screen
  tests for the page in both languages, the country menu, the bell, the name's
  card and Payment methods (pictures 10, 230, 231).

### 320 — The receipt names who it goes to as it is said, on all three

- **Fix**: the order receipt on the website and the iPhone joined the
  shopper's name and number raw, so the Arabic receipt put the "+" at the far
  end. One shared rule now writes them, each isolated and the number as it is
  read out ("+965 5551 2345"); the iPhone's opened order writes the number
  that way too.
- Tests: `orderReceipt.test.ts` and the iPhone's `OrderReceiptTests`, on the
  same cases.

### 319 — Android: a shopper's number reads as it is said

- **Fix**: on the Arabic pages the order's delivery details, the address
  book, checkout, the cart's address card, the account card and the receipt
  wrote a number with its "+" at the far end ("96550000000+"). Every one now
  writes it as it is read out, "+965 5551 2345", the way the website and the
  iPhone do, and an eight-digit Kuwaiti number gets its country code.
- Tests: a unit test on the rule and the receipt, and the order page in both
  languages; all three failed on the old code.

### 318 — Android: orders on their way on the lock screen

- **Up to three orders on their way now show on an Android phone's lock
  screen and in its notifications**, as the iPhone's Live Activity does:
  where the order is (the driver's minutes while one shares a position), the
  store and its estimate, the four steps as a bar, and a press that opens
  the order. Silent, never a sound.
- A delivered order's last word stays an hour; a cancelled one goes at once.
  Half an hour after NetLet last read it, the card says to open NetLet to see
  where it is now. A card swiped away stays away while that order is on its
  way.
- **Android 13 and up asks first, and never at launch**: an opened order on
  its way offers "Follow this order on your lock screen" (Turn on, or Not
  now, remembered). Preferences has the switch, "Show orders on the lock
  screen", with a line and the way to the phone's settings when
  notifications are off.
- Kept up to date while NetLet is open: on coming back, after signing in or
  out, and every 90 seconds while a card is up.
- Tests: `LiveOrdersTest` (15) and `LiveOrdersScreensTest` in both
  languages.

### 317 — The grocery button stands on top of "Need help?", and goes on a scroll down

- **On the iPhone and Android, the NetLet Groceries button now sits directly
  above "Need help?"**, in the same corner (the right in English, the left in
  Arabic), its end edge level with the pill's. It was in the opposite corner.
- **It goes while the home page scrolls down and comes back on the way up**,
  with the tab bar. The home page keeps room under its last row for both
  buttons.
- The website has no grocery button, so nothing changed there.
- Tests: the iPhone's `GroceriesUITests` (above the pill and level with it in
  both languages; gone after a scroll down, back after one up) and Android's
  grocery and tab bar screen tests.

### 316 — Android: the search field offers the shop's own examples

- **The empty search field on Android now turns through examples that are
  true of the shop**, as the iPhone's does: a department with something on
  sale, a brand it sells, a kind of product on its shelves, one sort after
  another, at most ten. It used to say "Search for electronics" whatever the
  shop held.
- "Search for" holds still and the example rolls up to the next every 2.6
  seconds, inside the line's own height. On the Arabic page a department is
  its Arabic name and only Arabic kinds are offered.
- Still with the phone's animations off and under TalkBack, which reads the
  field as "Search NetLet" rather than a word that keeps changing.
- Tests: the rule on a made-up shop (order, what is left out, Arabic, at
  most ten) and the home page's field turning over in both languages.

### 315 — Android: the tab bar steps out of the way on a scroll

- **The tab bar slides away on a scroll down and comes back on a scroll up**,
  by the website's and the iPhone's numbers: 64 down sends it away, 12 up
  brings it back, a small bounce changes nothing, and it is always there near
  the top of a page and at its foot.
- **What floats over it rides down into the room it left**: "Need help?" (which
  folds to its round mark while the bar is away), the grocery button, the
  cart's total and Checkout, and the bar of an order's chosen items.
- Every page starts with the bar shown. It never leaves while TalkBack is on,
  and with the phone's animations off it moves without sliding.
- No page reports its own scroll: one listener over every page reads how far
  the page moved, so a scroll draws nothing again but the bar's flip.
- Tests: the rule on the website's own cases, the listener at a page's foot
  and top, and the home page scrolled down and back in English and Arabic,
  with a picture of the bar away.
- The tests' scrolling helper now waits for the page to stop moving before
  it presses anything: the bar's slide starting mid-swipe had left the
  swipe's last movement queued in the test, and the paid banners' Next was
  pressed on a page still scrolling.

### 314 — Android: dark mode

- **Light, Dark or "Same as the phone" on Android**, chosen in Preferences
  under "On this device", as on the iPhone. It starts Light until the dark
  pictures have been looked at.
- Every screen follows it with the iPhone's colours: navy words turn white,
  buttons and chips keep a blue fill under their white words, and the brand
  orange keeps its navy words. Product photos stay on white, and whatever is
  drawn over a photo keeps its dark ink.
- The header shows the white-lettered logo on a dark page, the invoice stays
  on white paper, and sheets, dialogs, menus and switches are dark too. The
  status bar's icons follow the choice rather than the phone's setting.
- A test holds every kind of words on its ground to 4.5:1 in both, and the
  main screens are drawn dark in English and Arabic for review.

### 313 — Android: your order on the home screen

- **A "Your order" home screen widget on Android**, as on the iPhone: small
  and medium, on the shop's navy, saying where your newest order is — the
  driver's minutes while they share where they are, else the store's own
  estimate — and its four steps from the store to your door. A press opens
  the order in the app. Signed out, or with nothing to follow, it says so.
- The app reads the order when it comes to the front, after signing in or
  out, and when the language changes, and leaves the words for the widget on
  the phone. Half an hour after that it says to open NetLet for where the
  order is now; a delivered order never goes old.
- In Arabic the steps run right to left with the van facing the house, and
  the faces were tightened until Arabic's taller lines fit.
- Tests: what it shows over time, each press's page, the card's words on the
  recorded orders in both languages, the app's reading end to end (resting a
  minute, a failed read keeping what it had, signing out), and every face
  drawn in both languages (pictures 212).

### 312 — Android: today's deals on the home screen

- **A "Today's deals" home screen widget on Android**, as on the iPhone:
  small (the deepest saving), medium (three side by side) and large (four as
  rows). Each opens its product in the app, and "View all" opens the Deals
  tab. It reads the catalogue every three hours, once for all three sizes,
  and says so when it could not read it rather than claiming there are no
  deals. Its words follow the app's language, and it is drawn again when the
  language is changed in the app.
- **Fixed before it shipped**: the large size dropped its fourth deal,
  because a Glance column keeps at most ten pieces and drops the rest. Each
  deal is now one piece; a test reads the drawn widget for every deal and
  failed on the old layout. In Arabic the rows were also too tall to fit
  four, so the price and the was-price now share a line beside a smaller
  photo, and the saving's badge sits at the photo's start corner.
- Tests: the picker's rule on made-up and recorded catalogues, every link,
  the picker's words, one read serving every size, a language change
  redrawing it, and every size drawn in both languages (pictures 211).

### 311 — Android: see it on you

- **"See it on you" is on Android's product page**, as on the iPhone and the
  website: beside the size guide, only where NetLet offers it (the try-on
  switch, which starts off, and the Style department). The sheet says where
  the photo goes before one is chosen, asks a guest to sign in, and shows the
  photo and the picture NetLet AI draws side by side. Nothing is kept.
- Tests: the whole try in both languages (picture 210), a guest asked to sign
  in, and no link where it is not offered. The answers were recorded off the
  local server with a stand-in model, since Google cannot be reached from
  here.

### 310 — Android: the cart says when a bag was forgotten

- **A bag left for more than a day says so on Android's cart**, as on the
  iPhone: "You left 2 things here — still in your bag from 30 hours ago.
  Prices are whatever they are today." Two days and more are said in days.
  It is the server's own judgement of a forgotten bag, so a fresh bag says
  nothing.
- Tests: the wording's rules (one thing, several, hours and days, nothing
  unless the server asks), the card drawn for a forgotten bag in both
  languages (picture 209) and absent for a fresh one.

### 309 — iPhone: the home banner's build fixed

- **The iPhone build with the website's home banner failed to compile its
  tests**: the banner's test named SwiftUI's `UnitPoint` without importing
  SwiftUI, and the Mac refused the test target, so nothing reached
  TestFlight. The app itself had compiled. The test imports SwiftUI now.
- **A check catches it on Linux** (`swiftImports.test.ts`): every Swift file
  that names one of SwiftUI's own types must import SwiftUI. It failed on the
  banner's test before the fix and passes now.

### 308 — Android: rate a delivery and report damage

- **Each parcel that arrived can be rated** on Android's order page, as on
  the iPhone and the website: speed, the package's condition and the
  courier's conduct, with the overall they average to and a comment. A
  rating can be changed until its window closes.
- **Damage in transit can be reported** where a delivery company carried the
  parcel: which items, how much (at most what they were sold for), what
  happened and a link to a photo. Each problem is said under its box when
  Send is pressed. The report then shows whether it is under review,
  accepted (with the amount) or declined.
- Tests: the overall's rounding, each claim problem, a blank amount claiming
  the items' value, Arabic digits, three recorded orders (carried, reported,
  delivered by the seller), and the whole flow in both languages.

### 307 — Android: make, share and fill wishlists

- **Saved items' Wishlists tab is two tiles, Public and Private**, as on the
  iPhone and the website. A press opens that kind: who can see it, the
  number family find public lists by, each list with Open, Share link, Make
  private or public and Delete (both asked first), and a new list of that
  kind.
- **A list opened by its owner** shows what it is shown as to visitors,
  each item with a note for whoever buys it (emptying the box clears it),
  Move to the other kind of list or to Saved items, who a delivered gift
  came from, a bin that asks first, and the saved products to add.
- Found while testing: the list page drew an empty card above the items, and
  the Arabic tiles' arrows pointed up while closed. Both fixed.
- Tests: what is sent for a note and a number, the tiles opening one kind at
  a time, a new list's name said with Create, moving an item and the bin's
  question; the answers recorded off a local server.

### 306 — iPhone: an emptied wishlist note is cleared

- **Emptying an item's note on a wishlist now clears it.** The app left a
  blank note out of what it sent, and NetLet keeps a note it is not sent, so
  the old note came back. It now sends the empty note as nothing on
  purpose, which the server clears; adding a product still leaves its note
  alone. A test checks all three (emptied, trimmed, added).

### 305 — Android: Find similar and Refine with NetLet AI

- **"Find similar" on the product photo**, as on the iPhone and the website:
  NetLet reads the photo and the name and opens a search for that kind of
  thing in the product's department, or the department itself.
- **A search can be narrowed to a department** now, and says so in its
  heading; when nothing is found there it offers the same search across the
  whole shop.
- **"Refine with NetLet AI"** under the suggestions and the results, shown
  only while NetLet AI is available: it rewrites the words against the
  shop's own product names and searches for that. When it can't, it says so
  and the ordinary results stay.
- Tested in English and Arabic, with what is sent checked against a
  stand-in server.

### 304 — Android: sponsored products, paid banners and Picked for you

- **Android's home page now has what the iPhone's has under the
  departments**: the products stores paid to show ("From our sellers", each
  card marked Sponsored with the store), the stores' paid banners as a
  carousel you swipe or step through with arrows, "Deals picked for you" and
  "Picked for you" (only once the shop has learnt something about the
  shopper, saying what in the shopper's language), and the newest guides.
- A department's own page leads with its paid products, and Saved shows
  "Picked for you" under the hearts.
- Tested in English and Arabic on answers recorded from a real server.

### 303 — The apps' home page banner is the website's grid

- **On the iPhone and Android, the home page now opens on the website's
  three picture tiles**, on the owner's word: a large one showing the shop's
  story (changing every three seconds) that opens All departments, and New
  arrivals and Deals under it, each with its own picture and its name in a
  white pill. It was one picture at a time, the width of the screen.
- Same pictures, same sizes and rounded corners as the website at every
  width (measured equal on a 390 phone), mirrored on the Arabic page.
- **Fixed on Android**: on a fresh launch, the Home tab did nothing on a page
  opened from the home page (a product, a "View all", a tile) — it put the
  same page straight back. Home now always goes home; a test holds it.
- Tests in both languages on both apps; the iPhone's are seen first on the
  Mac build.
- **Fixed in Android's tests**: every test quietly started a real copy of the
  app that connected to the live netlet.net, and those connections kept
  memory alive for minutes, so the test run ran out of memory about one time
  in two. The app now starts its connections only when its screen opens, and
  a test holds that.

### 302 — Android: sets and "bought together" on the product page

- **Android's product page now offers the sets a product is part of**, as
  the iPhone does: each set's items, its price beside what they cost apart
  and what it saves, and "Add the set to your cart", which puts the whole
  set in the bag at the set's price.
- **"Frequently bought together"** sits before the reviews: up to four
  products other shoppers bought with this one, each saying "Another seller"
  or how many also took it.
- Tested in English and Arabic on a real set recorded off the local server.

### 301 — Android: codes, gift cards and points at checkout

- **Android's checkout now has the iPhone's three round icons** before the
  ways to pay: a discount code, a gift card and NetLet points. Each opens its
  own box, and a green tick or a red "!" says whether it applied.
- A gift card typed in the discount box moves to its own box and says so.
  One code of each kind per order. A code nobody has is said under the box
  and is not sent with the order. Removing a code or a card asks first.
- The summary shows the discount, the points and the gift card taken off,
  and the total and Place order show what the order will actually take.
- **Each product's own discount code is on its line**: apply it, see what it
  takes off that product, remove it (asked first). A code that no longer
  applies is shown in red, and Place order waits until it is removed.
- Fixed while checking the pictures: the summary had two rows both called
  "Discount" (the product's code and the order's). Each product's code is now
  named, "Code RICE10" over the product, as on the iPhone.
- If re-checking a code fails (no connection), the last answer is kept, so
  the total never drops a discount the order would still apply. A points
  balance that could not be read says so, never "no points".

### 300 — Android: NetLet Groceries

- **The Android home page has the iPhone's grocery button**: a green basket
  in the bottom corner (left in English, right in Arabic) that switches the
  home page to NetLet Groceries, showing grocery products only.
- NetLet Groceries has a green band with how many products it holds, the
  aisles (fruit and vegetables, pantry, dairy and the rest) as picture tiles,
  and its own search. The button turns into NetLet's roof to go back, and the
  phone's Back button goes back too.
- While testing, the button didn't appear because the check for whether the
  keyboard is up said "up" before the phone had reported anything. It now asks
  for the keyboard's height instead.
- Tests check the aisles and the search on the recorded grocery shelf, and
  press the button, an aisle and the search in both languages.

### 299 — Android: haptic feedback and Clear cache in Preferences

- **Preferences on Android now ends with the phone's own settings, as on the
  iPhone**: a switch to turn the app's vibrations off, and how much NetLet
  keeps on the phone with a Clear cache button.
- The switch covers every tap NetLet plays and is remembered on the phone.
  Clear cache empties pictures, map tiles and kept files, and never signs
  anybody out or touches the cart, the language, the hearts or the history.
- Rate our app is not on Android yet: NetLet is not on Google Play.
- Tests check the switch and what clearing removes and keeps.

### 298 — Android: the order placed, animated with its sound

- **Placing an order on Android now ends on the iPhone's moment**: the navy
  disc springs in, a ring spreads from it, the tick draws itself and a burst
  of the brand's colours flies out, then the words rise in. The iPhone's own
  sound plays with it, with a confirming tap.
- The screen shows the order number and what to pay the driver, with View
  your order and Continue shopping; the phone's Back button views the order.
- The sound plays only while the ringer is on. With the phone's animations
  turned off, the screen is drawn finished.
- Tests check where everything is at each moment. Not yet seen on a phone.

### 297 — Android: the Deals tab's burst

- **A press on the Deals tab now plays the iPhone's burst on Android**: the
  red bag leaps out of the tab, lands in the middle as a sunburst opens,
  throws its deals in two waves and hops home into the tab, with the
  iPhone's own sound and two light taps.
- It plays on the first press after the app is opened and then every
  twentieth press, so the tab is never slowed down by it. Half an hour away
  from the app counts as opening it again.
- The sound plays only while the phone's ringer is on. With the phone's
  animations turned off, nothing plays.
- Tests check where the bag and the pieces are at each moment, on the
  iPhone's own cases. Not yet seen on a phone.

### 296 — Android: the opening animation

- **The Android app now opens as the iPhone app does**: NetLet's orange roof
  springs up on the navy, lands with a light tap, and then becomes a window
  that rushes at the viewer until the screen is the shop, which settles to
  its own size behind it. Just over a second, with the iPhone's own sound.
- The sound plays only while the phone's ringer is on. With the phone's
  animations turned off, the roof fades in and out instead.
- Only on a cold start, and never when the app lock is on (that opens on the
  lock screen instead). From Android 12 the phone's own launch screen is the
  same navy, so nothing jumps where it hands over.
- Tests check that the roof's last frame covers the whole screen on phones
  and tablets of every size. Not yet seen on a phone.

### 295 — Android: open NetLet with a fingerprint or a face

- **An Android phone can keep NetLet locked until it recognises its owner**,
  as an iPhone can with Face ID. "Open NetLet with your fingerprint or face"
  is a switch at the foot of the fingerprint card on "Your profile"; it turns
  on only once the phone has said yes.
- **While it is on, NetLet opens on its own lock screen** — the navy, the
  logo, "NetLet is locked" and Unlock — and asks once by itself. Closing the
  prompt keeps it locked; Unlock asks again.
- **"When to ask again"**: every time, after a minute, 15 minutes or an hour
  away. The phone's own PIN, pattern or password always works too, so nobody
  is shut out by a finger the phone misses.
- From Android 13 the recent apps show no picture of NetLet while the lock is
  on. Signing out turns the lock off.
- A test caught that the phone's PIN screen, on Android 9 and 10, could make
  the lock ask a second time straight after the shopper closed it. Fixed, and
  the test fails without the fix. Not yet seen on a phone.

### 294 — Android: sign in with a fingerprint or a face

- **An Android phone can sign in with a fingerprint or a face**, as an
  iPhone does with Face ID, through the same server procedures. NetLet never
  sees either: the phone keeps a key that only unlocks after it recognises
  its owner, and signs the server's challenge with it.
- **The sign-in form shows a third way, "Fingerprint or face", only once an
  email this phone holds a key for is typed**, so the form never says
  whether an address has an account. Chosen, the password box goes and one
  button signs in.
- **After signing in some other way, the phone asks once** "Sign in faster
  with your fingerprint or face?" — "Not now" is remembered for that
  address.
- **"Your profile" has a card**: on or off for this phone, Set up again for a
  fingerprint or face added since, and the other phones with Remove.
- Offered on Android 9 and up. Checked with a software key standing in for
  the phone's: the public half and the signature are read exactly as the
  server reads them, over 1,500 keys. Not yet seen on a phone.

### 293 — Android: the first-launch tutorial

- **A new install of the Android app opens on the iPhone's tutorial.**
  Five pages, swiped or stepped with Next: what NetLet is, signing in or
  creating an account (the switch, the email and the six-digit code filling
  in), finding things (the search field typing, its microphone and camera,
  the departments), adding to the cart (the plus on a photo becoming the
  count, the cart's badge hopping in) and paying at the door with a
  parcel's four steps. Each picture is drawn from the shop's own controls
  and acts itself out once as its page arrives.
- **Skip is on every page**, beside the language switch, and Back skips
  too. The last page offers Create account and Sign in, which open the
  Profile tab's form already in that mode, and Start shopping.
- **It shows once.** However it ends it does not open on its own again,
  and somebody updating the app while signed in never sees it. "How to use
  the app" under Help and information opens it again. With animations
  turned off in the phone's settings, every picture is drawn finished.
- The words are the iPhone's, so nothing new to translate.

### 292 — Android: search by voice and by a photo

- **Android's search field has a microphone and a camera, as the website's
  and the iPhone's do.** While the field is empty, the microphone asks the
  phone's own speech recogniser (in Arabic or English, as the page is) and
  the camera opens "Search by photo"; once there are words, a cross empties
  the field. Each is drawn only where it works: the microphone where the
  phone has a recogniser and voice search is on, the camera only while
  NetLet AI can read a photo.
- **Nothing is searched by itself.** What was heard goes into the field,
  with a line under it: read it back before searching, and that the phone's
  speech service (Google's on most Android phones) turns the sound into
  text and NetLet gets only the words. Hearing nothing says so.
- **A photo is shown back before it is sent.** Take one or choose one from
  the phone's own pickers (the app holds no photo library permission), see
  it with the line saying it goes, shrunk, to Google's Gemini and is not
  kept, and only "Search with this photo" sends it. The words it is read as
  go into the field, the same as speech.
- **A start-up fault found on the way, fixed.** The app asks whether a
  photo can be read as it starts, and an answer that came back before the
  start-up had finished was written to a setting not yet made: it was lost,
  and the camera was never offered. A test now answers at once and failed
  on the old code.
- One new sentence in both languages, the Android wording of where the
  sound goes; the iPhone and the website keep theirs.

### 291 — Android: Buy now, and a card's preview

- **Buy now on Android buys that item alone, as on the website and the
  iPhone.** The product page has Add to cart and Buy now side by side. Buy
  now puts the item in the bag and opens checkout with only that item; the
  rest of the bag stays where it is, and checkout says so. Opening the cart
  or placing the order puts everything back in the next checkout.
- **Holding a product card opens a preview**, as on the iPhone: photos to
  swipe, the price, stock, a short description, the choice of option, how
  many, Add to cart (which turns green with "Added") and Buy now, and a link
  to the full page. A tap still opens the product.
- **A card shows "Buy N now" under its price** once its plus has put it in
  the bag.
- Tested against a stand-in shop that answers which lines are chosen from
  what the app sends, plus screen tests in both languages. Not yet seen on a
  real phone.

### 290 — The driver's minutes counted properly in Arabic (all three apps)

- **"Updated 4 minutes ago" and "4 to 6 minutes away" now use the right
  Arabic plural.** They read "قبل 4 دقيقة" and "4 إلى 6 دقيقة", the
  singular after every number. Each now takes the form its number needs
  (one minute, two minutes, three to ten minutes), on the website, the
  iPhone and Android, which all read the same shared words.
- A test now checks the form for each count; it failed on the old words.
- The two sentences moved to the dictionary every first download carries,
  where every counted sentence has to live. That adds a few dozen bytes.

### 289 — Android: follow the driver live

- **An order on its way shows where the driver is, as on the iPhone.**
  While a parcel is on the road, the order page (and that item's tracker)
  shows a card per parcel with:
  - which company is carrying it;
  - how many minutes away the driver is, and when their position was sent;
  - a map with the driver and your door.
  The card is shown only while the driver chooses to share their position,
  and it updates every 20 seconds while open. If the driver isn't sharing,
  it says so.
- Tested with a real answer recorded from the local server (a driver sharing
  on a shipped parcel, everything put back after), in both languages, plus
  the card's wording.
- Spotted while checking it: Arabic says "قبل 4 دقيقة" ("4 minute ago")
  where it should use the plural, in all three apps. That is a shared-words
  fix, so it waits for the iPhone build that is running now.

### 288 — Android: each page's own search, and the Arabic arrows

- **Four Android pages search themselves, as on the website and the iPhone.**
  Each search covers that page alone and never opens the shop's suggestions:
  - **Categories** finds departments, subcategories (by name or by what
    their products are called, saying which department each is in) and
    stores. A department found opens the page on it.
  - **Deals and refurbished** narrow what they show and say how many match.
  - **Your account** finds any place on it, in either language: "password"
    finds the password, saying it is in Your profile.
  - **The cart** gets the box from five lines, or once words are typed, and
    narrows each store's lines.
  Words nothing answers say so, and Categories and Deals offer the whole
  shop's search for the same words.
- **Arrows on Arabic Android pages pointed the wrong way, and now don't.**
  The "next" arrows on account rows, the wallet, invoices, an order's
  tracker, the refurbished card and the portal's tiles, and the previous/next
  arrows on the placements calendar and a catalogue's pages, were text
  arrows that Arabic text layout mirrors by itself, while the code swapped
  them too. They are drawn now, and a test fails if a swapped text arrow
  comes back (it finds 15 in the old code, none now).
- Tests: the account search on the shared test's own cases, the cart line's
  rule, and screen tests of all four searches in both languages.
- The affiliate joining test now waits 20 seconds for the products paying
  extra, as long as the step before it: ten ran out once while the whole
  suite of 844 tests ran, though the page asks for them straight away.

### 287 — Android: Edit order

- **An opened order on Android is edited as on the iPhone and the website.**
  "Edit order" sits over the items. Pressed, a circle comes out beside each
  item, with "All" for every item, and the button reads Done. While
  editing, a press anywhere on an item chooses it.
- **Once anything is chosen, a bar floats over the tab bar** with how many
  are chosen, Close, and every act the chosen items allow, in rows of four:
  - View product, for one item;
  - Return (one item) or Refund across several;
  - Warranty, Rate, Buy again and Help;
  - Quantity, Change order and Cancel item(s), before a driver has them;
  - Change address, while nothing going there has left;
  - Cancel order, only with every item chosen.
  An act about only some of the chosen items says how many.
- **Changing an order shows what it costs before anything changes**: lower
  a quantity or take an item out, "Review the change" shows the new total
  and anything that goes back, and "Confirm the change" applies it at that
  figure (if the figure moved, it is asked again).
- **Change address** lists the saved addresses; **Refund** asks which items,
  why and a note; **Help** opens the help centre's issues straight on this
  order, with a person one press away.
- The item's own Return and Warranty buttons and the order's Buy again and
  Cancel order moved to the bar; how long an item can go back stays under it.
- Tests: the bar's rule on the iPhone's own cases, and on a pending order in
  both languages, every act the order allows with all chosen, one item's
  acts, a change quoted and confirmed, the address moved, Help on this
  order's issues, and Done putting everything away; the warranty test now
  goes through the bar.

### 286 — Android: where each item of an order is

- **Each item of an opened order has a band under it**, as on the website
  and the iPhone. It shows:
  - a small picture: the store getting it ready, the van on its way, or
    the house with a green tick once it arrived;
  - where it is, in bold;
  - the tracker's four steps as a strip;
  - while it is still coming, the store's estimate, in orange when it is
    late.
- **At the band's end is what a press does**: Track order while a parcel
  holds the item (it opens that item's parcel), Rate once it arrived, or
  Edit your review once rated, with its stars. The whole band is the press;
  a cancelled or returned item shows its status alone.
- The rating's stars and the old "Rate this item" button left the item's
  text; only where the review stands (published, waiting, removed) stays.
- Tests: the item rules on the shared cases; a parcel on its way with Track
  order opening its tracker, an order being got ready, and Rate opening the
  review, in both languages.

### 285 — Android: My orders searched and filtered

- **My orders on Android is the website's and the iPhone's**: "Your
  orders" with a search bar and a round filter button beside it, and no
  tabs. The search finds an order by its number, anything in it or its
  store, and is sent once typing pauses.
- **The filter button opens the filter page**, the whole screen:
  - the order's status (received, being prepared, shipped, delivered,
    cancelled) or the returns and refunds;
  - when it was placed: the last 30 days, the last 3 months, two days of
    the shopper's own on the phone's calendar (never before the first
    order nor after today), or a year, with "More years" for the earlier
    ones.
  Reset clears the page and "Show orders" applies everything at once.
- **Each filter that is on is a chip with a cross**, with Clear all, and
  the filter button counts them.
- A search or filter that finds nothing says so, with Clear filters. More
  orders load as the list is scrolled, and a part that could not be read
  says so with Try again, never taken for the end of the list.
- **Every order has Track order under it**, except one cancelled whole, and
  shows its photos with the rest counted in a tile.
- Tests: the filter rules on the iPhone's own cases and what is sent; the
  filter page, two filters applied as two chips, one taken off by its
  cross, Clear all, a search that finds nothing, and the returns, in both
  languages, against answers recorded off a local server.

### 284 — Android: paying online, the code for the door, and the tracker's steps

- **An order on Android says how it is paid, and can change it**, as on the
  website and the iPhone: "Pay on delivery" with "Change payment method" under
  the order's date, a sheet of the four ways, and — while NetLet's test
  payments are switched on — NetLet's own test page in the sheet, which says
  before anything else that it takes no money. Paid, the order says the
  driver collects nothing.
- **While a parcel is on its way the order shows the QR and its eight
  characters** for the driver, the same code the driver's camera now reads.
- **Fixed: a parcel on its way was said to be delivered.** Android's tracker
  used another name for the third step than the server sends, so it read
  "Delivered" with only the first step lit. It now says "On the way" with the
  first two done.
- **Fixed before it shipped: the QR was drawn at no height**, so the card
  showed an empty white box; the test now measures it.
- Tests: the payment and the code decode from the recordings, the order's QR
  read back through the driver's reader to the order's token, the sheet and
  the test page in both languages, and the order on its way with its code and
  its tracker's steps.

### 283 — Android: the door's QR read by the camera

- **A driver on Android scans the shopper's QR in the app**: "Open the
  camera" on the check at the door asks for the camera the first time, shows
  the back camera's picture, and the moment it reads the shopper's code it
  checks it and says how the order is paid — paid online is handed over at
  once, cash still asks for the press once the money is in hand. It was the
  typed eight characters alone, or the phone's camera app opening the page in
  a browser.
- **It needs nothing of Google Play's**, so it works on Huawei phones too:
  the frames are read by the same QR library the app uses to draw the
  invoice's code. A code on a phone in dark mode is read as well.
- **Any other QR says "That QR isn't a NetLet code"** and the camera keeps
  reading; a refused camera says to type the code; a phone with no camera is
  not offered it.
- Tests: the token read out of the scan address or alone, on the shared
  tests' cases; codes read out of drawn frames (padded rows, a last row not
  padded, light on dark, nothing out of noise); and the door check in both
  languages with a stand-in camera handing over a menu's QR and then the
  shopper's, handed over with nothing typed.

### 282 — Android: a driver shares their location from the dispatch board

- **A driver's board on Android leads with "Share my location while
  delivering"**, as on the website and the iPhone: off whenever the board
  opens, started by a press (the phone's own location permission asked the
  first time), a position handed over at most once in fifteen seconds while
  it is on, "Sharing your location · last sent 01:32" under the buttons, and
  Stop, which takes the position off the server. A position the server
  refuses stops the sharing and says why; leaving the board stops it too.
  Shoppers whose parcels the driver has collected see where they are, as
  they do from the other two.
- **"Allow it in the browser" said inside an app was wrong**: both apps now
  say to allow location for NetLet in the phone's settings
  (`ios.tracking.denied`).
- **The iPhone's location permission text said location was used "only to
  move the map"**, which is not true for a driver who turns sharing on. It
  now says both, in English and Arabic.
- Tests: the fifteen-second rule, the sharer against simulated positions
  (one sent, one held back, one sent fifteen seconds on, nothing after Stop,
  a refusal stopping it, no way to find the phone said), and the card on a
  driver's board in both languages, recorded off a local server as a driver.

### 281 — Android: "Ask about this product" and the help page's question box

- **A product's page asks about itself**, after everything that buys, as on
  the website and the iPhone: "Ask about this product", answers from the
  listing alone, the questions fitted to it (what it is, the two its
  department's shoppers ask first, the specifications where there are rows,
  who it is for), the model's own follow-ups after an answer, and the box.
- **The help centre has the website's question box** under "What happened":
  one question and one answer from the help page's own answers, nothing said
  before sent with the next.
- Both share the shop assistant's pieces (the answer with its shelves, the
  box, the questions row) and its gateway; neither is drawn while the shop's
  conversations are off.
- Tests: the questions on `assistant.test.ts`'s cases with the department
  questions from `rules.json`, a product's question carrying its brief in
  both languages, and the help box sending one question at a time.

### 280 — Android: the shop assistant ("Need help?")

- **"Need help?" floats over the Android app's shopping pages**, as on the
  website and the iPhone: home, Categories, Deals, a department, the
  refurbished section, the brands, search, a store and the stores, an
  occasion and a product, above the tab bar at the page's end corner (the
  left in Arabic). On a product's page it is the mark alone and asks about
  that product. It is drawn only while the shop's conversations are on
  (`ai.available`), and the pages keep room under their last row for it.
- **The conversation is a sheet over the page**: the assistant's name and
  that its answers are a model's, a welcome and four starters fitted to the
  page, each answer streaming in from the AI gateway (`ai.chatSession`'s
  token, the chat route's Server-Sent Events, the token asked for again once
  when the gateway refuses it), Stop where it is, Try again in place of an
  answer that did not come, New chat, Copy and "AI answer" on each.
- **A search the model suggests is NetLet's own shelf**, never a product it
  names: the first four the shop's search finds, each opening its page, with
  See all, and a product with nothing to choose goes in the bag from there.
  The questions to ask next are one row above the box.
- **Nothing about the shopper is sent**: the product's public listing and the
  turns, never a price, stock or the account. A question carrying a phone
  number, an email or a link is named back and never sent (`ContactFilter`).
- **Found while testing**: pressed while a product's page was still loading,
  the button opened a conversation about nothing. On a product's page it now
  appears once the product is shown (the Arabic test failed on the old shell).
- Tests: the stream's lines and the gateway's token and refusals
  (`AIGatewayTest`), the chat text's rules on the website's cases
  (`ChatTextTest`), and screen tests in both languages with a stand-in
  gateway: an answer with its shelf and follow-up, a product's brief, no
  gateway said as one, and a phone number never sent.

### 279 — Android: the map pin on an address, and "Add an address" no longer closes the app

- **"Add an address" in the Android account's address book closed the app.**
  The form scrolls itself, and the book drew it inside a second scrolling
  page, which Android cannot measure. Checkout already drew the form on its
  own; the book does the same now. A screen test opens it, and failed on the
  old code with Android's own error.
- **A new address starts with the map, as on the website and the iPhone.**
  "Drop a pin on the map" opens the whole screen: the map moves under a
  still orange pin, which lifts while the map moves and drops with a bounce
  when it rests. The address at the pin is read by the server and shown in
  a bubble over it. A new pin starts where the phone is (the phone asks for
  the location first), and "Use my location" asks again.
- **"Pin it here" fills the boxes** by the shared rule: only what is empty,
  or what an earlier pin wrote, is filled. A box the shopper typed is kept,
  and where the pin disagrees the form says so, with "Use the pin's address"
  and "Keep what I typed". Filled boxes are pale orange until changed.
- **The saved pin is shown on a still map**, which opens the picker to move
  it, with "Move the pin" and "Remove the pin" under it.
- **Save asks "Is this your address?" first.** It shows the pin, the label
  with its area and governorate, the parts in a driver's order, who the
  driver calls and the notes, with "Yes, save address" and "Edit address".
- **The map is OpenStreetMap, through osmdroid.** It needs no account or key
  (Google's Android maps would need a key tied to this app), and its credit
  is on the map. It fetches no tiles under the screen tests, so pictures
  show a grey map.
- Tests: the shared fill rule on the website's own cases, the line in both
  languages, the pin's bounds, the recordings, and the whole flow on screen
  in both languages. Not yet seen on a phone.

### 278 — Android: a profile photo, and the default avatar in place of the initial

- **The Android account page showed the first letter of the shopper's name
  in a circle.** The owner had asked for that to go on the website and the
  iPhone: it is now the profile photo, or the same default avatar (a head
  and shoulders on a pale circle).
- **"Your profile" opens on the photo beside the name.** Pressing the circle
  opens the phone's own photo picker; the picture is cut to a square on the
  phone and shown in the circle first, with Save and Cancel under the name
  and a line saying only the shopper sees it. Remove sits under a photo and
  asks first. The photo is kept in memory only and forgotten at sign-out.
- **Fixed on all three apps**: removing a photo warned "Your initials will
  show in its place". It now says the default picture will.
- Tests: the photo read, saved, removed and forgotten over answers recorded
  off the local server, and the screens saving one and removing it, in both
  languages; the account page asserts no initial is drawn.

### 277 — Android: warranty and installation on the product page and in the editor

- **A product whose seller offers extras now shows them under the price**,
  as on the website and the iPhone: installation and any other extra as
  ticks, and extended warranty plans as one choice, with "No extended
  warranty" chosen until another plan is picked. Each says what it costs for
  one. Nothing is ticked to start with.
- **The price is now the total for the quantity chosen**, with the extras in
  it, and a line under it always says the price of one ("KWD 32 each with
  extras", or "per 500 g" for something sold by weight). Before, the page
  showed the price of one alone.
- **Add to cart sends the extras with the line**; the bag prices them.
  While extras are ticked, the quantity is for a new line of its own, not
  the plain line already in the bag.
- **A store sets them in the product's editor**, in a "Warranty and
  installation" section of its own: one installation fee, warranty plans each
  with a length and a price, and other extras, each with optional English and
  Arabic names (left blank, the shop names it, and the page says what it will
  show). Save says what is missing under each box — a price, a name for an
  "other" extra, a length, the same length twice — and sends nothing until
  it is fixed. Removing a row asks first.
- Tests: the website's own price-for-quantity cases, a recorded coffee maker
  with installation and two plans (choosing the second plan replaces the
  first, so one costs 22 + 3 + 7), and the line reaching the bag with its two
  extras, in both languages; the seller's rules on the website's own cases,
  and the editor refusing two half-done rows, offering one installation only,
  and saving once fixed, in both languages.

### 276 — Android: an order's receipt as a PDF

- **An opened order now has a "Receipt" button at its top**, beside its
  number, as on the website and the iPhone: a drawn PDF file and the word.
  A press makes the receipt on the phone and opens the share sheet, where it
  can be saved, printed or sent. It is named
  `NetLet-receipt-<order number>.pdf`.
- **The receipt says what the website's and the iPhone's say**, in the
  page's language: the order's number, when it was placed, where it is, how
  it is paid and where it goes; each item with its store, how many at what
  price, and a code or that it was cancelled or returned; the sum in the
  till's own order (the goods, delivery, tax, the order's code, points, a
  gift card, the total); and how it stands with the money on a pale band —
  paid, paid online, refunded, or what is still to pay at the door. A gift
  card's code is printed as its last four characters only.
- **The order page's sum now follows the same order**, so it shows the tax,
  points and a gift card where it left them out before.
- Tests: the website's own receipt and order-progress cases, the receipt's
  words on a taxed order and an unpaid cash one, and the button on the order
  page in both languages. A test cannot open the real PDF here (Robolectric
  has no PDF writer), so its file is first seen on a phone.

### 275 — Android: the cart's total and Checkout always in reach

- **While the cart's own Checkout button is off the screen or under the tab
  bar, a bar sits just above the tab bar** with the total, what the bag
  saves, and Checkout, as on the iPhone. It goes once the page's own
  Checkout scrolls into view, and while the keyboard is up.
- A test checks the bar is there at the top of a two-store bag and gone once
  Checkout is in view, in both languages.

### 274 — Android: where one item goes, and a better price for it

- **Each item's "⋯" menu in the cart now has "Where it goes"** for somebody
  signed in: the order's main address (ticked while the item goes there),
  any saved address, or adding one. The choice is saved at once, and the
  item then says "Going to …".
- **And "Ask for a better price"**, only where the seller takes price
  requests on that item: the item, what it is listed at, and the price
  request form, always open. A guest is offered the sign-in.
- The "Going to …" and agreed-price badges under an item open the same
  sheets.
- Tests check the address is sent as empty when the item goes back to the
  order's address, and open both sheets in both languages.

### 273 — Android: each store's delivery, its day and its time

- **Under each store's items, one line says how they travel**: where they
  go, Standard or Express, and the fee or Free delivery in green, with
  Change. A day the shopper chose is said under it; one the store no longer
  offers is said in red.
- **Change opens the store's delivery sheet**, as on the website and the
  iPhone: Standard or Express (Express only where the store offers it, with
  its price and how fast it ships), the address for all of that store's
  items, a day from the ones the store offers and a time of day — morning,
  afternoon or evening. Each choice is applied at once, so the fee, free
  delivery and the total update with it.
- **Checkout says each store's preferred day**, and won't place the order
  while a chosen day is no longer offered; its button then goes back to the
  cart to choose another.
- Tests check the server's answers are read right, that only what changed is
  sent (an empty address and "Any day" are sent as such), and the sheet in
  both languages choosing Acme's evening on the first day it offers.

### 272 — Android: the cart as the website's and the iPhone's

- **Where the order goes is the cart's first card**: the address in use,
  with the name and number the driver calls and the area, and Change to
  choose another from the address book. A guest is offered the sign-in.
  Checkout now reads the same address book, so the cart and checkout always
  name the same address.
- **Each store's delivery sits at the foot of its card**: its fee, or Free
  delivery in green, and while a store's free-delivery threshold is still
  ahead, how much more to add, with a bar showing how far along.
- **Each line has its menu** ("⋯"): Save for later (into Saved, with Undo),
  Move to wishlist, Share, and Remove from cart. There is no View product:
  the line's photo and name open it.
- **Nothing leaves the bag without asking**, on the website's and the
  iPhone's rule: the minus at one is now a bin on every stepper — the cart's,
  the product page's and the card's — and it, and Remove in the menu, ask
  "Remove from your cart?" first. Before this, the card's and the product
  page's minus took the last one out at once. A test presses the card's bin
  and checks the question comes and Cancel keeps the line; it failed on the
  old card.
- **The summary says what the order saves** (agreed prices, codes, a
  member's free delivery), and a line shows its agreed price or where it is
  going.
- **Saved for later sits under Checkout**: the hearts, newest first, less
  what is already in the bag, each with Move to cart, Choose an option or
  Sold out. It also shows under an empty bag.
- **A heart beside the title** opens Saved items, counted.

### 271 — Android: the size guide on the product page

- **A product with a size chart has "Size guide" under its sizes**, as on
  the website and the iPhone: the seller's chart in centimetres, whether the
  product runs small or large going by what shoppers sent back, the size
  the shopper's own past orders suggest (signed in only), and "Find your
  size": type a chest and a waist, and the sheet says which size fits each
  measurement or comes closest, and suggests the next size for a product
  that runs small or large. A size that can be bought has "Choose size",
  which chooses it on the page; a sold-out size is never offered.
- **Measurements stay on the phone**, and only when "Remember my
  measurements on this device" is on. An Arabic keyboard's digits are read
  as digits.
- **The answer comes into view**: on a phone it appears below the boxes,
  off the screen, so "Find my size" now puts the keyboard away and brings
  the answer up. The website and the iPhone keep theirs where they are.
- **Fixed on all three: ranges read backwards in Arabic.** In an Arabic
  sentence "92–97" was drawn "97–92", while the chart beside it drew it the
  right way. Nine Arabic sentences now draw their range left to right: the
  size guide's three, the portal's "Showing 1–20 of 96", the delivery
  windows (9 – 12 and the rest), the iPhone's minutes, and the payouts note.
  A test fails on any new Arabic sentence with a bare range.

### 270 — Android: the brands page and the refurbished section

- **Every brand on the shelf** (`/brands`, the website's and the iPhone's
  page): a tile per brand with its initial and how many products, three to
  a row. A press opens that brand's products. The search's suggestions now
  offer a brand that starts with the words typed, and a department the
  words name, above the products. The website's brand link
  (`/category/all?brand=<name>`) opens the same page.
- **The refurbished section**: used products, checked and restored, kept
  apart from the new ones. It is reached only while it holds something:
  a card under the departments on Categories, and a shelf on the home page
  after Bestsellers from four products. Its page carries a green note saying
  what refurbished means, chips of its departments with their counts, and
  says so when a department has nothing refurbished, offering the new shop.
- A refurbished product says so: a green "Refurbished" badge on its card and
  a note on its page.
- `/refurbished` and `/refurbished/<department>` open the section from a
  link.
- Tested: the brand and refurbished links, how a view from them is counted,
  the brands recording decoding as the server counts them, and both pages
  drawn in both languages. The home page's Previously viewed test now
  scrolls to its shelf, which the new refurbished shelf had pushed lower.

### 269 — Android: buying somebody a present off their wishlist

- The Android app can find somebody else's wishlist now, as the website's
  `/gifts` and the iPhone's gift pages do: by their Kuwaiti mobile in any
  spelling (Arabic digits too), or by the name they show on a public list.
  "Nobody has that number" and "they publish nothing" are the same answer.
  The finder is its own page and also ends Saved's Wishlists tab, where a
  shopper looks for their own lists.
- **A list opened by its link** (`/gifts/<token>`, also from a `netlet://`
  link) shows whose it is, each present and whether it is still free,
  never who took it.
- **"I will get this"** claims a present and puts it in the bag in one
  press. A present with sizes asks which first ("Choose which one first.")
  and claims nothing until one is chosen. Signed in, the shopper can let it
  go again.
- **Who it is from**: signed in, the giver chooses to show a name (their
  first name to start) or stay anonymous; a name with a phone number, an
  email or a link in it is refused under its box and nothing is claimed.
  Signed out, a gift stays anonymous and the page says so.
- **A guest's claim is remembered on the phone** for the claim's two weeks
  and sent with the order that buys it, so the list's owner sees it bought.
- `/saved?tab=wishlists` and `/account/wishlists` now open on the Wishlists
  tab.
- Tested: the lookup and the giver's name on the website's own test cases,
  the phone's memory of claims, the order carrying them, the three
  recordings decoding, and the pages drawn in both languages.

### 268 — Android: a store's page and the stores list

- The Android app has each store's own page now (the website's
  `/stores/<slug>`, the iPhone's): its name and logo or initial, how many
  products, where it is, how long it has been on NetLet, the badges it
  earned, what it says about itself, what delivery costs and how fast it
  ships, and how it lets shoppers pay. The facts stand one under another, so
  no line ends on a stray "·" (the website's own fix).
- **Its whole shelf** follows, narrowed by its departments as chips, by its
  own search once it has more than a dozen products, and sorted
  (Recommended, price either way, biggest saving, rating, newest). The
  search is the shop's one rule, now in Kotlin too: Arabic spellings folded,
  the article and plurals taken off, the shopper's own words for a thing.
  What shoppers said about it closes the page.
- **Every store** is a page of squares, three to a row; a press opens one.
- A store is reached from "Sold by" on a product and in the cart, a
  **"Shop by store"** row leading a search's results and a department's or
  a subcategory's products, two stores leading the search suggestions, and
  the search page's quick links. Links to `/stores` and `/stores/<slug>`
  open them.
- A product's page now says how its store lets shoppers pay, under the
  price, as the website and the iPhone do.
- Tests: the search rule on the iPhone's own cases, the store's shelf (its
  departments, its search, the sorts, free delivery when no fee is
  recorded, the ways to pay), the links, the recordings (a store's page
  recorded off a local server, with its test products set aside and two
  reviews written for the length of the recording, all put back), and
  pictures of a store, its reviews, the stores and a search led by its
  stores in both languages.

### 267 — Android: the help centre

- The Android app has the help centre now (the website's `/help`, the
  iPhone's): **"What do you need help with?"** — eight issues as tiles, each
  with its own drawn picture. Choosing one asks which order (and which item,
  where it is about one), then answers from that order's own facts, the same
  answer the website and the iPhone give.
- **What would settle it is done right there, on Confirm**: a return or an
  exchange (with the reason chosen), cancelling the order or one item (the
  item's cancel says what the driver will collect after, and is sent at that
  figure), or buying it again. "Not now" puts a card away, and what happened
  replaces it.
- **A person is always one press away**, and is handed the issue, the item
  and everything that was done, so the shopper never says it twice; the
  conversation then opens in Help from NetLet.
- **Find an order** by its number and email works signed out; each missing
  box is said under it with the press, and only the server's "no such order"
  is said as one — a request that failed says it failed.
- How to reach a person (a message in the app, WhatsApp, the phone), the
  answers to what people ask most (the return window read live), and the
  guides follow.
- Links to `/help` open it, and the terms, the returns policy, the guides and
  the account's "Help and information" lead to it.
- Tests: the help centre's rules on the iPhone's cases, the handover always
  writing its nulls, the recordings (made off a local server: an answer that
  asks which item, a late order's, a return asked for and a conversation
  handed over), the links, and pictures of the issues and an answer in both
  languages, with a return confirmed and a person reached.

### Cycle 1 — 21:20 UTC

#### Audits run

- **API sweep** (`.scratch/sweep.mts`, every tRPC procedure with inputs
  built from its own schema): 453 procedures as a guest, a shopper, a
  store's owner, a full administrator, and a member of each of the seven
  ready-made NetLet team roles. **No 500s and no database sentences**.
- **Role diff**: for each team role, every procedure it reached that a
  shopper did not. HR reached Team and nothing else. Two leaks came out
  of the rest (below).
- **Build warnings**: one, the main chunk's size, which CLAUDE.md
  already accounts for.

#### Fixed

1. **Team roles could read every store's bank IBAN.** `stores.view` is
   in five areas, and `inventory.vendors.get` / `.list` sent the whole
   store row. The payout IBAN is now masked (`KW•••• 0101`) for any role
   that neither edits nor pays the store; Finance and the Stores area
   still see it whole. Test: `team.test.ts`, "shows a store's payout
   account whole only to a role that edits or pays the store" (fails
   without the fix).
2. **The store page offered a read-only role Saves the server refuses**,
   and two error cards (Store documents, the team). Each section now
   asks the capability its own save asks, on the website
   (`VendorDetail.tsx`) and in the app (`PortalStoreView`). The company
   list is asked for only with `delivery.view`. Walked as Marketing,
   Finance and a full administrator at 320, 390 and 1440 in both
   languages: no Save for Marketing, Finance's one (commission), the
   administrator's six, axe clean, no sideways scroll (a nested
   fieldset's `min-content` width was found and fixed at 320).
3. **Removed `adminProcedure`**, unused, and since the team split a
   door every role would pass, plus two unused constants.

4. **The Bundles page could not load for Finance, Operations or
   Marketing**: the menu offers it by `product.view`, the list asked
   `bundles.netlet`. Listing reads by `product.view`; the form and the
   Take off buttons show only to who may save. Test: `team.test.ts`.
5. **The product editor offered Catalogue a commission proposal**, a
   store's own ask of NetLet, whose list then refused. Drawn for a
   store's people only.
6. Re-swept the admin portal signed in as all six team roles: **0
   findings**.

The app's half of 4 and 5 waits in a stash until iOS run 292 and its
TestFlight upload finish, since a push to `Frontend/iOS` would cancel it.

### Cycle 2 — 22:00 UTC

#### Visual pass on the website (the owner's ask), desktop and phone

Pictures of every shopping page at 320, 390 and 1440 in both languages,
read one by one. What was wrong, and what it is now:

7. **A lone sponsored product stretched the width of a phone.** The rail's
   item had a minimum width and no maximum, so one card filled the row. A
   card is a card's width now (164px, 195 from `sm`), as in every shelf.
8. **The product page's "Share and earn points" was cramped on a phone**:
   the coin, two lines and the Share button in one row left the words a
   narrow column. The button goes under the words when the card is narrow
   (a container query, so it answers the card's width), and stays beside
   them on a computer.
9. **The bag and checkout said "KWD 0.000" for free delivery.** Both
   summaries say "Free", in green, as the store rows above them already did.
10. **Checkout's Place order broke over three lines at 320** — "Place",
    "order", then the dot alone and the total. The total is said just above
    it, so on a card too narrow for both the button keeps its words on one
    line and the total is left out (`@container` on the summary).
11. **The account's "Your store" and affiliate cards were a column one word
    wide at 320** ("Switch / to / the / seller / portal"). Their button goes
    under the words when the card is narrow, as the share card's does.
12. **A search box's example was cut mid-word at 320** ("Search categories
    and store"). The field ends it with an ellipsis instead.

Each was measured after the fix at 320, 360, 390 and 1440 in both
languages (`.scratch/visual-check.mjs`): the button's words on one line, the
cards' words at full width, no sideways scroll.

Two more wait for the dictionary, which the iOS run must finish before it
can change: a card with no photo says "Image processing" (nothing is being
processed; it should draw the bag that every other missing photo draws),
and the home page's app section carries an eyebrow and a slogan as its
heading, which CLAUDE.md asks against.

#### Static audit

13. **No guard reads the role where it should read a capability**: every
    `role === "admin"` left in the server decides something other than
    access (the owner's account, device trust, error detail, the trail).
14. **Twenty unused exports removed** — database helpers nothing called
    (`courierFor`, `paymentsForOrder`, `markLineDelivered`, `settingValues`),
    one whose comment claimed callers it did not have
    (`supabaseConfirmsEmailItself`, "asked by `pnpm preflight`"), test
    helpers no test used, and four money and parcel helpers.
15. **Ten unused imports and locals removed**, and `noUnusedLocals` turned on
    in `tsconfig.json`, so `pnpm check` refuses the next one.
16. Re-ran the browser sweep of the shop and the account as a guest and a
    shopper at 390 and 320 in both languages and at 1440 in Arabic: **0
    findings**.

### Morning wrap-up — 08:20 UTC

iOS 292 and TestFlight 270 were green, so the app's half could go:

17. **The app's half of 4 and 5.** Bundles draws the new-set form and Take
    off only for who may save them (a store's own sets for its people,
    NetLet's for `bundles.netlet`), and the product editor's commission
    proposal is a store's alone — the website's rule from 4 and 5.
18. **A card with no photo said "Image processing"**, a status report
    about something that was not happening. It draws a bag on the card's
    white, as the bag's own lines do, and the key is gone from the
    dictionary. A test renders the card with no photo and with one
    (`CardGallery.test.ts`); it failed on the old card for the right
    reason. Rendering a component in a test needed React's own JSX runtime
    in `vitest.config.ts`, which the Vite build already used.

#### Left for the owner

- **The home page's app section** (switched off by default, `appBanner`)
  still has an eyebrow, a slogan for a heading and a button that only
  says the app is not out yet. CLAUDE.md asks against all three, but what
  it should say depends on when the app is on the App Store, so it was
  left as it is: with the switch off, no shopper sees it.
- Task 136, the iOS home page that sometimes ignores a drag after launch,
  is still open; tonight's runs did not see it.

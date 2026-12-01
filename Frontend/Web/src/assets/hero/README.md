# Home page pictures

The home page's front door (`HomeHero`) is a grid of three tiles. Two pictures
here stand in the small tiles, by file name (`TILE_FILES` in `HomeHero.tsx`):
`03-one-cart` is New arrivals and `04-unboxing` is Deals. Every other picture
is a slide in the large tile, after NetLet's street (`../auth/welcome.webp`), in
file-name order — `02-on-the-road`, `05-delivery` now. To reorder the slides,
rename them; to add one, give it the next number. To change a small tile's
picture, replace that file (same name).

- **Shape:** wide, 16:9, at least 1600 × 900. Each tile crops its picture to
  fill it — 16:10 on a phone, 2:1 on a tablet, 19:10 for the large tile and
  about 2:1 for the small ones on a wide screen — so keep what matters in the
  middle, a little below centre.
- **A large copy, for a sharp wide screen:** the same picture 3200 × 1800,
  saved under the same name in `large/` (`large/02-on-the-road.webp`). A wide
  screen draws the large tile up to about 1080px across, twice that on a
  Retina screen, so a 1600px picture is a little soft there; with a large copy
  it is not. The street has
  one in `../auth/large/welcome.webp`. Without one the picture itself is used.
- **Edges:** each tile's name sits in a white pill at its bottom corner on the
  page's start side (left in English, right in Arabic), so keep that corner
  calm.
- **File:** WebP at quality 80, under 150 KB. A slide is fetched just before
  it is shown, but each one is still a download on a phone.
- **A phone copy, if you can:** the same picture 960 px wide, WebP at quality
  about 78, saved under the same name in `phone/` (`phone/02-on-the-road.webp`).
  A phone downloads that instead — about half the bytes — and a picture with no
  phone copy is sent whole, so leaving it out only costs a phone the download.
  The street has one too, in `../auth/phone/welcome.webp`.
- **No words** in a picture: the tiles' names are the words, and a picture's
  words could not change with the page's language.

A picture that is removed simply stops being a slide, and a missing tile picture
is replaced by the last picture not used; with fewer than three pictures there
are no small tiles.

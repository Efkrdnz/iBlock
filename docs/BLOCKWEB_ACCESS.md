# BlockWeb access

Install the matching BlockSocial build on the server and clients with BlockPhone, Fabric API, Java 21 and Minecraft 1.21.1. Back up worlds before upgrading. Older servers do not understand page locks and can discard them when saving.

## Sharing a site

Choose Public directory or Unlisted when creating a site. To switch later, open the gear, toggle the listing and press Save. An unlisted site stays in the creator's Your sites list. It is excluded from the public New and Popular lists and their counts. BlockWeb has no separate search index.

Anyone who knows or guesses the address can open an unlisted site. Use an ordinary in-game address such as orchard.block/notes in the address bar, in a BlockWeb link or in Messages. Sharing a link never shares a password.

## Locking one page

1. Open the desired page as its creator. Tap the gear and choose Set page password.
2. Check the address, type a unique game-only password and press Enter or Save password. Avoid account passwords. The field accepts up to 64 characters and supports Backspace.
3. Use Change password to replace the password or choose Remove password to allow open reading. These actions take effect immediately on the server independently of the site listing.
4. To publish sensitive content, first create an empty or placeholder page, set its password, then edit its contents. Each page, including home, has its own setting.

Visitors are prompted on each new protected page request. A wrong or expired response prompts again. The creator can always read and edit. Site metadata and navigation names can remain visible. Page protection controls delivery of markup. It cannot revoke previously delivered content, browser history or copies of shared images.

## Storage and ownership

The server uses the connection's player UUID. Use authenticated multiplayer for reliable identities. Operator status grants no BlockWeb edit permission. Legacy sites default to listed, with unlocked pages. A site with no valid owner UUID stays reserved and read-only. Loading it raises a warning for manual review against trusted backups. Viewing a site never assigns ownership.

The setting client derives a 256-bit PBKDF2-HMAC-SHA256 verifier using 600,000 rounds and a fresh 128-bit salt. The server stores the salt and verifier in the page's lockV1 compound in blocksocial_web.dat. Treat world backups and verifier values as sensitive. Use trusted servers and encrypted connections. The server sends a salt and fresh random challenge to visitors. It checks a one-use HMAC response bound to the requesting player and current lock before returning markup. Challenges last two minutes. Replacing a lock, removing it or deleting a page invalidates the old lock. No ongoing read grant is stored.

## Reproduction

Run gradlew.bat :social:checkWebAccess :social:checkContacts for headless checks. In a disposable development checkout set FILM_CLIP to WebAccess and run gradlew.bat :social:runFilm for the integrated test. It creates a fresh flat world under social/build/film and captures the game framebuffer. The script expects the default classic phone at GUI scale 2 and 960 by 540 pixels. It uses one local client and a synthetic second creator. A synthetic local conversation supplies the clickable Messages link. No message is sent to another user.

A future server extension can reuse the policy at WebServer dispatch after establishing a trusted creator identity. This change exposes no automated authoring API.

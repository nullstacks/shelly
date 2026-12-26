# Shelly launch video

- `shelly-launch.mp4`: 1920x1080, for X and YouTube
- `shelly-launch-vertical.mp4`: 1080x1920, for Reels, Shorts and TikTok

Both are 7 seconds at 60 fps with an original soundtrack.
**The first second flashes quickly between light and dark. Warn viewers when you post it.**

## Change it

Needs Node 22.18 or later. Edit the words in `src/brand.json`, then:

```bash
npm install
npm run render        # out/hook.mp4
npm run render:tall   # out/tall.mp4
```

`assets.py`, `beach.mjs` and `moon.py` rebuild the pictures and sound. They expect the app's `main` branch in a folder named `shelly` next to this one.

Based on [viral-hook-launch](https://github.com/atharvamhaske/viral-hook-launch) (MIT, see `LICENSE-viral-hook-launch`). Rendered with [Remotion](https://www.remotion.dev/license), which has its own licence. Gabarito and Figtree are under the Open Font License, included in `public/brand`.

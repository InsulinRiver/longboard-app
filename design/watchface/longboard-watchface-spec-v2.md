# Longboard watch face

The phone and watch share one read-only glucose face. Implementation lives in `android/watch-core`, `android/wear`, and `android/watchface`. This note describes the shipped layout. It is not a medical specification.

The interactive face and the always-on face use the same positions. Always-on draws outlines instead of fills. Urgent low uses the hot-rod octagon (silver frame, dark well). High stays on the pale sky color and is never drawn in the urgent-low red. At 10 minutes the plate dims and the age stays. At 15 minutes the face shows dashes plus the age. A sensor low flag is the word LOW with no arrow.

The glucose number is the largest type on the face. Time, a three-hour chart, and chips for heart rate, steps, and IOB sit around it. Art generators under `design/watchface/art` and `design/watch` write local preview images. They are not part of the Android build.

Thresholds, colours, and stale timing are the constants in `android/watch-core`. Do not copy a personal glucose history into this repo.

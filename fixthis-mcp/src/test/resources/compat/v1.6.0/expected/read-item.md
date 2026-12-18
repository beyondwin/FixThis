# FixThis Feedback Handoff

- Package: `io.github.beyondwin.fixthis.sample`
- Feedback Items: `1`
- Screenshots: local debug artifacts available through FixThis tooling

## Item 1

Request:
Use the brand color

Target:
- Type: Compose semantics node
- Test Tag: `comp:MetricCard:summary`
- Role: `Card`
- Target confidence: high - inspect the source candidate first.
- Bounds: `10.0,100.0,310.0,200.0`

Likely Source:
1. `HomeScreen.kt:44` high confidence
   - matched: `MetricCard`
   - reasons: selected testTag, selected testTag convention composable, nearby testTag
2. `MetricCard.kt:12` medium confidence
   - matched: `MetricCard`
   - reasons: selected testTag
3. `Dashboard.kt:88` low confidence
   - matched: `MetricCard`
   - reasons: nearby testTag
Edit Surfaces (unpaired):
1. containerColor role=call-site -> `Checkout.kt:42` (conf=medium, why=style-intent,call-site)
   - edit-note: Check the caller

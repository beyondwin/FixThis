# FixThis Feedback Handoff

- Package: `io.github.beyondwin.fixthis.sample`
- Feedback Items: `3`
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

## Item 2

Request:
Add 16 dp here

Target:
- Type: Visual area
- Bounds: `10.0,20.0,210.0,120.0`
- Nearby UI: `none captured`
- Note: area selection only; verify screenshot and source candidates.

Likely Source:
- Boundary: visual area target; do not infer an exact Compose owner from nearby labels.
No source candidate from current evidence; search by target labels and request.

## Item 3

Request:
Check the footer

Target:
- Type: Visual area
- Bounds: `10.0,20.0,210.0,120.0`
- Nearby UI: `none captured`
- Note: area selection only; verify screenshot and source candidates.

Likely Source:
- Boundary: visual area target; do not infer an exact Compose owner from nearby labels.
No source candidate from current evidence; search by target labels and request.

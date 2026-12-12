// @requires (none)
// Pixel positions belong to the current rendering only. Keep identity and
// natural image bounds with each target, even inside an overflow group.
function layoutPins(pins, height, touch) {
  const gap = touch ? 44 : 40;
  const edge = touch ? 22 : 18;
  const capacity = Math.max(2, 1 + Math.floor((height - edge * 2) / gap));
  const rows = [...pins].sort((a, b) => a.y - b.y || a.number - b.number);
  if (rows.length > capacity) {
    const count = rows.length - capacity + 1;
    const candidates = rows.filter(pin => !pin.active);
    const group = candidates.slice(-count);
    const grouped = new Set(group);
    const visible = rows.filter(pin => !grouped.has(pin));
    visible.push({group, y: group[0].y, number: group[0].number});
    return layoutPins(visible, height, touch);
  }
  let next = edge;
  const placed = rows.map(pin => {
    const center = Math.max(next, pin.y);
    next = center + gap;
    return {...pin, center};
  });
  next = Math.max(height - edge, edge + (rows.length - 1) * gap);
  for (let i = placed.length - 1; i >= 0; i--) {
    placed[i].center = Math.min(placed[i].center, next);
    next = placed[i].center - gap;
  }
  return placed;
}

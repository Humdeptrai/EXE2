/** Convert wheel motion only inside overflowing admin table cards. Touch stays native. */
export function attachHorizontalTableWheel(root: HTMLElement) {
  function wheel(event: WheelEvent) {
    if (event.ctrlKey || event.metaKey || event.defaultPrevented || !(event.target instanceof Element)) return;
    const card = event.target.closest<HTMLElement>(".op-table-card");
    if (!card || !root.contains(card)) return;
    const scroll = card.querySelector<HTMLElement>(".op-table-scroll");
    if (!scroll || scroll.scrollWidth <= scroll.clientWidth) return;
    const control = event.target.closest("select,textarea,input[type=number]");
    if (control && control === document.activeElement) return;
    const scale = event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? scroll.clientWidth : 1;
    const delta = Math.abs(event.deltaX) > Math.abs(event.deltaY) ? event.deltaX : event.deltaY;
    if (!delta) return;
    // Keep vertical page motion out of this region, even at the horizontal edge.
    event.preventDefault();
    scroll.scrollLeft = Math.max(0, Math.min(scroll.scrollWidth - scroll.clientWidth, scroll.scrollLeft + delta * scale));
  }
  root.addEventListener("wheel", wheel, { passive: false });
  return () => root.removeEventListener("wheel", wheel);
}

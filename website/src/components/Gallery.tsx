import { useCallback, useRef, useState } from "react";

interface Slide { img: string; alt: string; title: string; caption: string; }
interface Props { base: string; }

function buildSlides(base: string): Slide[] {
  return [
    { img: base + "screenshots/deals.webp", alt: "Deals feed with calendar strip, store filters and priced deal cards", title: "Deals", caption: "Multi-store feed with a -7 to +21 day calendar, store chips and in-feed search." },
    { img: base + "screenshots/game-details.webp", alt: "Game details page with trailer, screenshots and store prices", title: "Game details", caption: "Trailers, a swipeable fullscreen screenshot viewer and side-by-side store prices." },
    { img: base + "screenshots/search.webp", alt: "Cross-store search results for Elden Ring with prices", title: "Search", caption: "Progressive live search across all three stores, ranked by relevance." },
    { img: base + "screenshots/wishlist.webp", alt: "Wishlist with a saved free game and Remove all action", title: "Wishlist", caption: "Saved games in local Room storage, with cross-store pricing and undoable clear." },
    { img: base + "screenshots/game-details-dark.webp", alt: "Game details page in Dark theme", title: "Dark theme", caption: "The details page in Dark: balanced slate surfaces for low-light hunting." },
    { img: base + "screenshots/game-details-amoled.webp", alt: "Game details page in AMOLED true-black theme", title: "AMOLED theme", caption: "True #000000 black in AMOLED mode — easy on OLED screens and batteries." },
    { img: base + "screenshots/appearance.webp", alt: "Appearance settings with theme cards, accent colours and font picker", title: "Appearance", caption: "Four themes, six accent presets plus a custom colour wheel, and 15 bundled fonts." },
    { img: base + "screenshots/settings.webp", alt: "Settings landing with Appearance, User Preferences, Diagnostics, About and Support", title: "Settings", caption: "Appearance, preferences, diagnostics, about and support — everything in its place." },
  ];
}

export default function Gallery({ base }: Props) {
  const slides = buildSlides(base);
  const railRef = useRef<HTMLDivElement>(null);
  const lockRef = useRef(false);
  const unlockRef = useRef<number | undefined>(undefined);
  const dragRef = useRef<{ id: number; startX: number; startLeft: number } | null>(null);
  const [active, setActive] = useState(0);

  const step = useCallback(() => {
    const rail = railRef.current;
    if (!rail || rail.children.length < 2) return 252;
    const a = rail.children[0] as HTMLElement;
    const b = rail.children[1] as HTMLElement;
    const s = b.offsetLeft - a.offsetLeft;
    return s > 0 ? s : a.offsetWidth + 22;
  }, []);

  const goTo = useCallback((i: number, smooth = true) => {
    const rail = railRef.current;
    const idx = Math.max(0, Math.min(slides.length - 1, i));
    setActive(idx);
    if (!rail) return;
    const st = step();
    const max = Math.max(0, rail.scrollWidth - rail.clientWidth);
    const target = Math.min(idx * st, max);
    lockRef.current = true;
    window.clearTimeout(unlockRef.current);
    rail.scrollTo({ left: target, behavior: smooth ? "smooth" : "auto" });
    unlockRef.current = window.setTimeout(() => { lockRef.current = false; }, 720);
  }, [slides.length, step]);

  const onScroll = () => {
    const rail = railRef.current;
    if (!rail || lockRef.current || dragRef.current) return;
    const idx = Math.round(rail.scrollLeft / step());
    const clamped = Math.max(0, Math.min(slides.length - 1, idx));
    setActive((prev) => (prev === clamped ? prev : clamped));
  };

  const onPointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    const rail = railRef.current;
    if (!rail || e.pointerType !== "mouse") return;
    dragRef.current = { id: e.pointerId, startX: e.clientX, startLeft: rail.scrollLeft };
    rail.classList.add("dragging");
    rail.setPointerCapture(e.pointerId);
  };
  const onPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const rail = railRef.current;
    const d = dragRef.current;
    if (!rail || !d || e.pointerId !== d.id) return;
    rail.scrollLeft = d.startLeft - (e.clientX - d.startX);
  };
  const endDrag = (e: React.PointerEvent<HTMLDivElement>) => {
    const rail = railRef.current;
    const d = dragRef.current;
    if (!rail || !d || e.pointerId !== d.id) return;
    dragRef.current = null;
    rail.classList.remove("dragging");
    const st = step();
    goTo(Math.round(rail.scrollLeft / st), true);
  };

  return (
    <div className="gallery-shell">
      <style>{".gallery-slide .phone{transition:border-color .3s, box-shadow .3s}.gallery-slide.active .phone{border-color:rgba(180, 144, 255,.7);box-shadow:0 0 0 2px rgba(124, 58, 237,.4),0 30px 70px -18px rgba(0,0,0,.85)}"}</style>
      <div
        className="gallery-rail"
        ref={railRef}
        onScroll={onScroll}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={endDrag}
        onPointerCancel={endDrag}
        aria-label="Screenshots gallery. Scroll or drag sideways."
      >
        {slides.map((s, i) => (
          <article key={s.img} className={"gallery-slide" + (i === active ? " active" : "")} aria-hidden={i !== active}>
            <div className="phone">
              <span className="side-btn power" />
              <span className="side-btn vol" />
              <span className="side-btn left" />
              <div className="phone-screen">
                <img src={s.img} alt={s.alt} draggable={false} loading={i < 2 ? "eager" : "lazy"} />
              </div>
            </div>
            <div className="gallery-cap">
              <h3>{s.title}</h3>
              <p>{s.caption}</p>
            </div>
          </article>
        ))}
      </div>
      <div className="gallery-controls">
        <button type="button" className="gbtn" aria-label="Previous screenshot" disabled={active === 0} onClick={() => goTo(active - 1)}>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 5l-7 7 7 7"/></svg>
        </button>
        <div className="gdots" role="tablist" aria-label="Choose screenshot">
          {slides.map((s, i) => (
            <button key={s.title} type="button" role="tab" aria-selected={i === active} aria-current={i === active} className="gdot" onClick={() => goTo(i)}>{s.title}</button>
          ))}
        </div>
        <button type="button" className="gbtn" aria-label="Next screenshot" disabled={active === slides.length - 1} onClick={() => goTo(active + 1)}>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 5l7 7-7 7"/></svg>
        </button>
      </div>
      <div className="gallery-counter">{active + 1} / {slides.length} — {slides[active].title}</div>
    </div>
  );
}

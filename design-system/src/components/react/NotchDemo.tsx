import { useEffect, useRef, useState } from "react";
import {
  ClipboardIcon,
  Image01Icon,
  QrCodeIcon,
  TextIcon,
} from "@hugeicons/core-free-icons";
import tokens from "../../../design/tokens.json";
import { TrayIcon } from "./TrayIcon";

export type IslandState = "collapsed" | "expanded";
type NotchPage = "clipboard" | "pairing";

type MenuTheme = "light" | "dark";

const galleryCapacity = tokens.gallery.capacity;

const gallery = [
  {
    id: 1,
    kind: "text",
    title: "https://example.com/design/notch",
    meta: "Text · just now",
    highlight: true,
  },
  {
    id: 2,
    kind: "image",
    title: "Screenshot",
    meta: "Image · 2 min ago",
    highlight: false,
  },
  {
    id: 3,
    kind: "text",
    title: "2FA 812 440",
    meta: "Text · 8 min ago",
    highlight: false,
  },
  {
    id: 4,
    kind: "text",
    title: "halcyon@studio.dev",
    meta: "Text · 12 min ago",
    highlight: false,
  },
  {
    id: 5,
    kind: "image",
    title: "Photo",
    meta: "Image · 20 min ago",
    highlight: false,
  },
  {
    id: 6,
    kind: "text",
    title: "pnpm build && pnpm preview",
    meta: "Text · 34 min ago",
    highlight: false,
  },
  {
    id: 7,
    kind: "text",
    title: "Jl. Senopati No. 8, Jakarta",
    meta: "Text · 1 hr ago",
    highlight: false,
  },
  {
    id: 8,
    kind: "image",
    title: "Screenshot",
    meta: "Image · 1 hr ago",
    highlight: false,
  },
  {
    id: 9,
    kind: "text",
    title: "https://hugeicons.com/icons/stroke-rounded",
    meta: "Text · 2 hr ago",
    highlight: false,
  },
  {
    id: 10,
    kind: "text",
    title: "SPRING25 · 20% off",
    meta: "Text · 3 hr ago",
    highlight: false,
  },
  {
    id: 11,
    kind: "image",
    title: "Photo",
    meta: "Image · 4 hr ago",
    highlight: false,
  },
  {
    id: 12,
    kind: "text",
    title: "Remember to pair the new phone",
    meta: "Text · 5 hr ago",
    highlight: false,
  },
];

export default function NotchDemo({
  playground = false,
}: {
  playground?: boolean;
}) {
  const [state, setState] = useState<IslandState>(
    playground ? "collapsed" : "expanded"
  );
  const [page, setPage] = useState<NotchPage>("clipboard");
  const [menu, setMenu] = useState<MenuTheme>("dark");
  const [hovering, setHovering] = useState(false);
  const [items, setItems] = useState(gallery);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const requested = params.get("state");
    if (requested === "collapsed" || requested === "expanded") {
      setState(requested);
    }
    if (requested === "pairing" || params.get("page") === "pairing") {
      setState("expanded");
      setPage("pairing");
    }
    if (params.get("menu") === "light") setMenu("light");
  }, []);

  const effective: IslandState =
    state === "collapsed" && hovering ? "expanded" : state;
  const compact = effective === "collapsed";

  return (
    <div className={playground ? "notch-playground" : "demo"}>
      {!playground && (
      <div className="demo__bar">
        <span className="demo__bar-label">State</span>
        <div className="segmented" role="group" aria-label="Island state">
          {(["collapsed", "expanded"] as const).map((value) => (
            <button
              key={value}
              type="button"
              aria-pressed={state === value}
              onClick={() => {
                setState(value);
                setHovering(false);
              }}
            >
              {value[0].toUpperCase() + value.slice(1)}
            </button>
          ))}
        </div>
        <span className="demo__bar-label">Menu bar</span>
        <div className="segmented" role="group" aria-label="Menu bar appearance">
          <button
            type="button"
            aria-pressed={menu === "dark"}
            onClick={() => setMenu("dark")}
          >
            Dark
          </button>
          <button
            type="button"
            aria-pressed={menu === "light"}
            onClick={() => setMenu("light")}
          >
            Light
          </button>
        </div>
      </div>
      )}

      <div
        className={playground ? "notch-stage notch-stage--playground" : "notch-stage"}
        data-menu={menu}
      >
        <div className="notch-menubar">
          <strong>Tray</strong>
          <span>File</span>
          <span>Edit</span>
          <span>View</span>
          <div className="notch-menubar__right">
            <span>Wi-Fi</span>
            <span>100%</span>
            <span>Mon 18:24</span>
          </div>
        </div>

        <div
          className="notch-island"
          data-state={effective}
          aria-live="polite"
          onMouseEnter={() => setHovering(true)}
          onMouseLeave={() => setHovering(false)}
        >
          <div className="notch-rest">
            <span
              className="notch-rest__dot notch-rest__dot--on"
              aria-hidden="true"
            />
            <span className="notch-rest__label">
              {compact ? "Tray" : "Tray · Pixel 10a"}
            </span>
            <span className="notch-rest__count">{items.length}</span>
          </div>

          <div className="notch-body">
            <div className="notch-tabs" role="tablist" aria-label="Notch pages">
              <button
                type="button"
                role="tab"
                aria-selected={page === "clipboard"}
                aria-label="Clipboard"
                className="notch-tab"
                onClick={() => setPage("clipboard")}
              >
                <TrayIcon icon={ClipboardIcon} size={15} />
                {page === "clipboard" && <span>Clipboard</span>}
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={page === "pairing"}
                aria-label="Pairing"
                className="notch-tab"
                onClick={() => setPage("pairing")}
              >
                <TrayIcon icon={QrCodeIcon} size={15} />
                {page === "pairing" && <span>Pairing</span>}
              </button>
              <span className="notch-status">Paired</span>
            </div>

            {page === "clipboard" ? (
              <ClipboardPage items={items} onClear={() => setItems([])} />
            ) : (
              <PairingPage onDone={() => setPage("clipboard")} />
            )}
          </div>
        </div>

        {state === "collapsed" && (
          <p
            style={{
              position: "absolute",
              left: 20,
              bottom: 18,
              margin: 0,
              color: menu === "dark" ? "#a1a1a6" : "#6e6e73",
              fontSize: 12,
            }}
          >
            Hover the extension just below the menu bar.
          </p>
        )}
      </div>
    </div>
  );
}

function ClipboardPage({
  items,
  onClear,
}: {
  items: typeof gallery;
  onClear: () => void;
}) {
  const listRef = useRef<HTMLDivElement>(null);
  const [thumb, setThumb] = useState({
    visible: false,
    height: 0,
    offset: 0,
  });

  function measure() {
    const element = listRef.current;
    if (!element) return;

    const maxScroll = element.scrollHeight - element.clientHeight;
    const visible = maxScroll > 1;
    const height = visible
      ? Math.max(16, element.clientHeight * (element.clientHeight / element.scrollHeight))
      : 0;
    const maxTop = element.clientHeight - height;
    const offset =
      maxScroll > 0 ? (element.scrollTop / maxScroll) * maxTop : 0;

    setThumb({ visible, height, offset });
  }

  useEffect(() => {
    measure();
  }, [items]);

  useEffect(() => {
    const element = listRef.current;
    if (!element) return;

    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  return (
    <div className="notch-page">
      <div className="notch-gallery-meta">
        <span>Paired with Pixel 10a</span>
        <span>
          {items.length} of {galleryCapacity}
        </span>
      </div>

      <div className="notch-scroll">
        <div className="notch-recent" ref={listRef} onScroll={measure}>
          {items.length === 0 ? (
            <div className="notch-empty">
              Your last 12 copied items will appear here.
            </div>
          ) : (
            items.map((item) => (
              <div
                key={item.id}
                className={`notch-row${item.highlight ? " notch-row--highlight" : ""}`}
              >
                <span className="notch-row__thumb">
                  <TrayIcon
                    icon={item.kind === "image" ? Image01Icon : TextIcon}
                    size={15}
                  />
                </span>
                <span className="notch-row__text">
                  <span className="notch-row__title">{item.title}</span>
                  <span className="notch-row__meta">{item.meta}</span>
                </span>
              </div>
            ))
          )}
        </div>

        {thumb.visible && (
          <span
            className="notch-scroll__thumb"
            style={{
              height: `${thumb.height}px`,
              transform: `translateY(${thumb.offset}px)`,
            }}
            aria-hidden="true"
          />
        )}
      </div>

      <div className="notch-actions">
        <button
          type="button"
          className="notch-btn"
          onClick={onClear}
          disabled={items.length === 0}
        >
          Clear
        </button>
        <button type="button" className="notch-btn">
          Unpair
        </button>
      </div>
    </div>
  );
}

function PairingPage({ onDone }: { onDone: () => void }) {
  return (
    <div className="notch-page">
      <div className="notch-pairing">
        <h4>Pair your phone</h4>
        <p>Scan with Tray on Android</p>
        <QrMock />
        <span className="notch-countdown">Expires in 01:58</span>
        <button
          type="button"
          className="notch-btn"
          onClick={onDone}
          style={{ width: "140px", flex: "none" }}
        >
          Cancel
        </button>
      </div>
    </div>
  );
}

export function QrMock() {
  const cells = Array.from({ length: 11 * 11 }, (_, index) => {
    const x = index % 11;
    const y = Math.floor(index / 11);
    const finder =
      (x < 3 && y < 3) || (x > 7 && y < 3) || (x < 3 && y > 7);
    return finder || (x * 3 + y * 5 + index * 7) % 5 < 2;
  });

  return (
    <div className="notch-qr" aria-label="Placeholder QR code">
      {cells.map((on, index) => (
        <span key={index} data-on={on} />
      ))}
    </div>
  );
}



import { useMemo, useState } from "react";
import {
  Alert02Icon,
  ArrowRight01Icon,
  BatteryFullIcon,
  Cancel01Icon,
  CheckmarkCircle02Icon,
  ClipboardIcon,
  ComputerIcon,
  Copy01Icon,
  Image01Icon,
  InformationCircleIcon,
  Link01Icon,
  LockKeyIcon,
  Moon02Icon,
  QrCodeIcon,
  RefreshIcon,
  Search01Icon,
  Settings01Icon,
  Shield01Icon,
  SignalFull02Icon,
  SmartPhone01Icon,
  Sun03Icon,
  TextIcon,
  Tick02Icon,
  Upload01Icon,
  Wifi01Icon,
} from "@hugeicons/core-free-icons";
import { iconStroke, iconSizes, TrayIcon } from "./TrayIcon";

const icons = [
  { name: "Text", icon: TextIcon, use: "Text previews and text results" },
  { name: "Image01", icon: Image01Icon, use: "Image previews and thumbnails" },
  { name: "QrCode", icon: QrCodeIcon, use: "Pairing code" },
  { name: "SmartPhone01", icon: SmartPhone01Icon, use: "This phone / paired phone" },
  { name: "Computer", icon: ComputerIcon, use: "Mac / paired Mac" },
  { name: "Upload01", icon: Upload01Icon, use: "Send action" },
  { name: "CheckmarkCircle02", icon: CheckmarkCircle02Icon, use: "Success and copied" },
  { name: "Cancel01", icon: Cancel01Icon, use: "Cancel and dismiss" },
  { name: "Alert02", icon: Alert02Icon, use: "Recoverable failure" },
  { name: "InformationCircle", icon: InformationCircleIcon, use: "Permission and boundary notes" },
  { name: "LockKey", icon: LockKeyIcon, use: "Pairing key and secure storage" },
  { name: "Shield01", icon: Shield01Icon, use: "Authenticated / trusted state" },
  { name: "Wifi01", icon: Wifi01Icon, use: "Local network and discovery" },
  { name: "SignalFull02", icon: SignalFull02Icon, use: "Status bar" },
  { name: "BatteryFull", icon: BatteryFullIcon, use: "Status bar" },
  { name: "Clipboard", icon: ClipboardIcon, use: "Clipboard result" },
  { name: "Copy01", icon: Copy01Icon, use: "Copy action" },
  { name: "Tick02", icon: Tick02Icon, use: "Compact confirmation" },
  { name: "Refresh", icon: RefreshIcon, use: "Find Mac / retry" },
  { name: "Search01", icon: Search01Icon, use: "Discovery and search" },
  { name: "Settings01", icon: Settings01Icon, use: "Settings" },
  { name: "Link01", icon: Link01Icon, use: "Link content" },
  { name: "ArrowRight01", icon: ArrowRight01Icon, use: "Forward / one-way flow" },
  { name: "Sun03", icon: Sun03Icon, use: "Light appearance" },
  { name: "Moon02", icon: Moon02Icon, use: "Dark appearance" },
];

export default function IconGallery() {
  const [query, setQuery] = useState("");
  const [size, setSize] = useState<keyof typeof iconSizes>("lg");
  const [stroke, setStroke] = useState(iconStroke);

  const filtered = useMemo(() => {
    const value = query.trim().toLowerCase();
    if (!value) return icons;
    return icons.filter(
      (item) =>
        item.name.toLowerCase().includes(value) ||
        item.use.toLowerCase().includes(value)
    );
  }, [query]);

  return (
    <div className="demo">
      <div className="icon-toolbar">
        <input
          className="input icon-search"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder="Search the Tray icon set…"
          aria-label="Search icons"
        />
        <span className="demo__bar-label">Size</span>
        <div className="segmented" role="group" aria-label="Icon size">
          {(Object.keys(iconSizes) as (keyof typeof iconSizes)[]).map((key) => (
            <button
              key={key}
              type="button"
              aria-pressed={size === key}
              onClick={() => setSize(key)}
            >
              {iconSizes[key]}
            </button>
          ))}
        </div>
        <span className="demo__bar-label">Stroke</span>
        <div className="segmented" role="group" aria-label="Icon stroke">
          {[1.5, 1.8, 2].map((value) => (
            <button
              key={value}
              type="button"
              aria-pressed={stroke === value}
              onClick={() => setStroke(value)}
            >
              {value}
            </button>
          ))}
        </div>
        <span className="caption" style={{ marginLeft: "auto" }}>
          {filtered.length} of {icons.length}
        </span>
      </div>

      <div className="icon-grid">
        {filtered.map((item) => (
          <div className="icon-tile" key={item.name} title={item.use}>
            <span className="icon-tile__icon">
              <TrayIcon
                icon={item.icon}
                size={iconSizes[size]}
                strokeWidth={stroke}
              />
            </span>
            <span className="icon-tile__name">{item.name}</span>
            <span className="icon-tile__use">{item.use}</span>
          </div>
        ))}
      </div>

      {filtered.length === 0 && (
        <p className="caption" style={{ padding: 24, margin: 0 }}>
          No icons match “{query}”.
        </p>
      )}
    </div>
  );
}

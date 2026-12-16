import { useEffect, useState } from "react";
import {
  BatteryFullIcon,
  SignalFull02Icon,
  Tick02Icon,
  Wifi01Icon,
} from "@hugeicons/core-free-icons";
import { QrMock } from "./NotchDemo";
import { TrayIcon } from "./TrayIcon";

type Screen = "home" | "pairing" | "share" | "result";
type PhoneTheme = "light" | "dark";

export default function MobileDemo() {
  const [screen, setScreen] = useState<Screen>("home");
  const [theme, setTheme] = useState<PhoneTheme>("light");

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const requested = params.get("screen");
    if (
      requested === "home" ||
      requested === "pairing" ||
      requested === "share" ||
      requested === "result"
    ) {
      setScreen(requested);
    }
    const phone = params.get("phone");
    if (phone === "light" || phone === "dark") setTheme(phone);
  }, []);

  return (
    <div className="demo">
      <div className="demo__bar">
        <span className="demo__bar-label">Screen</span>
        <div className="segmented" role="group" aria-label="Phone screen">
          {(["home", "pairing", "share", "result"] as const).map((value) => (
            <button
              key={value}
              type="button"
              aria-pressed={screen === value}
              onClick={() => setScreen(value)}
            >
              {value[0].toUpperCase() + value.slice(1)}
            </button>
          ))}
        </div>
        <span className="demo__bar-label">Theme</span>
        <div className="segmented" role="group" aria-label="Phone theme">
          <button
            type="button"
            aria-pressed={theme === "light"}
            onClick={() => setTheme("light")}
          >
            Light
          </button>
          <button
            type="button"
            aria-pressed={theme === "dark"}
            onClick={() => setTheme("dark")}
          >
            Dark
          </button>
        </div>
      </div>

      <div className="phone-stage">
        <div className="phone" data-theme={theme}>
          <div className="phone__screen">
            <PhoneStatus />
            <div className="phone__island" aria-hidden="true" />
            <div className="phone__content">
              <div className="phone__scroll">
                {screen === "home" && <HomeScreen />}
                {screen === "pairing" && <PairingScreen />}
                {screen === "share" && <ShareScreen />}
                {screen === "result" && <ResultScreen />}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function PhoneStatus() {
  return (
    <div className="phone__status">
      <span>18:24</span>
      <span style={{ display: "flex", alignItems: "center", gap: 6 }}>
        <TrayIcon icon={SignalFull02Icon} size={14} />
        <TrayIcon icon={Wifi01Icon} size={14} />
        <TrayIcon icon={BatteryFullIcon} size={18} />
      </span>
    </div>
  );
}

function HomeScreen() {
  return (
    <>
      <header className="app-header">
        <h3>Tray</h3>
        <p>Send text and images from this phone to your Mac&apos;s clipboard.</p>
      </header>

      <section className="phone-card">
        <div className="phone-card__head">
          <b>This phone</b>
          <span className="status status--positive">Paired</span>
        </div>
        <div className="phone-kv">
          <span>Mac</span>
          <b>Tray-26e5</b>
        </div>
        <div className="phone-kv">
          <span>Phone label</span>
          <b>Pixel 10a</b>
        </div>
        <button type="button" className="phone-btn">
          Pair with another Mac
        </button>
        <button type="button" className="phone-btn phone-btn--secondary">
          Unpair
        </button>
      </section>

      <section className="phone-card">
        <div className="phone-card__head">
          <b>Mac on this network</b>
        </div>
        <div className="phone-row">
          <span className="phone-dot" />
          Found Tray-26e5
        </div>
        <button type="button" className="phone-btn phone-btn--secondary">
          Find Mac
        </button>
      </section>

      <div className="phone-notice">
        Tray needs local network permission to find your Mac on this Wi-Fi.
        Nothing leaves your network, and there is no cloud, account or analytics.
      </div>
      <p
        style={{
          margin: "16px 0 0",
          textAlign: "center",
          color: "var(--ds-color-tertiary)",
          fontSize: 11,
        }}
      >
        One-way: phone → Mac
      </p>
    </>
  );
}

function PairingScreen() {
  return (
    <>
      <header className="app-header">
        <h3>Pair your phone</h3>
        <p>Open Tray on your Mac, choose Pair phone, then scan the code.</p>
      </header>

      <section className="phone-card" style={{ display: "grid", justifyItems: "center" }}>
        <div style={{ zoom: 1.35, margin: "10px 0 16px" }}>
          <QrMock />
        </div>
        <span className="mono" style={{ color: "var(--ds-color-secondary)", fontSize: 12 }}>
          Expires in 01:58
        </span>
      </section>

      <button type="button" className="phone-btn">
        Scan with camera
      </button>
      <button type="button" className="phone-btn phone-btn--ghost">
        Back
      </button>
    </>
  );
}

function ShareScreen() {
  return (
    <>
      <header className="app-header">
        <h3>Send to Mac</h3>
        <p>Nothing is sent until you tap Send.</p>
      </header>

      <section className="phone-preview">
        <span className="phone-preview__label">Text</span>
        <span className="phone-preview__text">
          https://example.com/design/notch — the pure black island should read as
          part of the notch.
        </span>
      </section>

      <div className="phone-kv" style={{ marginTop: 12 }}>
        <span>Send to</span>
        <b>Tray-26e5</b>
      </div>

      <button type="button" className="phone-btn">
        Send
      </button>
      <button type="button" className="phone-btn phone-btn--ghost">
        Cancel
      </button>
    </>
  );
}

function ResultScreen() {
  return (
    <div className="phone-result">
      <div>
        <div className="phone-result__icon">
          <TrayIcon icon={Tick02Icon} size={30} strokeWidth={2} />
        </div>
        <h3>Copied on your Mac</h3>
        <p>The text is on the clipboard and ready to paste. Nothing else left your network.</p>
        <button type="button" className="phone-btn" style={{ width: 220 }}>
          Done
        </button>
      </div>
    </div>
  );
}



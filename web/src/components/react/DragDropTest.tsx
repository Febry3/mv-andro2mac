import { useState, type DragEvent } from "react";

type Dropped = {
  kind: string;
  title: string;
  image?: string;
} | null;

export default function DragDropTest({ compact = false }: { compact?: boolean }) {
  const [dropped, setDropped] = useState<Dropped>(null);
  const [over, setOver] = useState(false);

  function onDragOver(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    event.dataTransfer.dropEffect = "copy";
    setOver(true);
  }

  function onDrop(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setOver(false);

    const raw = event.dataTransfer.getData("application/x-tray-item");
    if (raw) {
      try {
        setDropped(JSON.parse(raw) as Dropped);
        return;
      } catch {
        /* Fall through to plain text. */
      }
    }

    const text = event.dataTransfer.getData("text/plain");
    if (text) setDropped({ kind: "text", title: text });
  }

  return (
    <div
      className={`drag-test${compact ? " drag-test--compact" : ""}${over ? " drag-test--over" : ""}`}
      onDragOver={onDragOver}
      onDragLeave={() => setOver(false)}
      onDrop={onDrop}
    >
      {dropped ? (
        <div className="drag-test__result">
          <span className="drag-test__label">Dropped {dropped.kind}</span>
          {dropped.kind === "image" && dropped.image ? (
            <img src={dropped.image} alt="Dropped item" />
          ) : (
            <p>{dropped.title}</p>
          )}
          <button
            type="button"
            className="btn btn--secondary btn--sm"
            onClick={() => setDropped(null)}
          >
            Reset
          </button>
        </div>
      ) : (
        <>
          <strong>Drop here to test</strong>
          <p>Drag a clipboard row out of the notch. Text and image items both work.</p>
        </>
      )}
    </div>
  );
}

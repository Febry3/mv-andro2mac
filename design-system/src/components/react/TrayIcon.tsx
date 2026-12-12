import { HugeiconsIcon, type IconSvgElement } from "@hugeicons/react";

export const iconSizes = {
  sm: 16,
  md: 20,
  lg: 24,
  xl: 32,
} as const;

export const iconStroke = 1.8;

export type IconSize = keyof typeof iconSizes | number;

interface TrayIconProps {
  icon: IconSvgElement;
  size?: IconSize;
  strokeWidth?: number;
  label?: string;
  className?: string;
  color?: string;
}

/**
 * The single icon renderer for Tray. Hugeicons Stroke Rounded on a 24×24 grid,
 * currentColor by default, 1.8 stroke unless a surface explicitly needs another.
 */
export function TrayIcon({
  icon,
  size = "md",
  strokeWidth = iconStroke,
  label,
  className,
  color = "currentColor",
}: TrayIconProps) {
  const pixels = typeof size === "number" ? size : iconSizes[size];

  return (
    <HugeiconsIcon
      icon={icon}
      size={pixels}
      strokeWidth={strokeWidth}
      color={color}
      className={["ds-icon", className].filter(Boolean).join(" ")}
      aria-hidden={label ? undefined : true}
      aria-label={label}
      role={label ? "img" : undefined}
      focusable="false"
    />
  );
}

import { useEffect, useState } from 'react';

/**
 * True iOS-style Liquid Glass Optical Lens Map:
 * Creates a smooth convex-edge normal map (no muddy blur).
 * Light bends sharply along the rounded perimeter while the center stays crystal clear.
 */
function buildLiquidLensMap(size = 128): string {
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  if (!ctx) return '';

  const img = ctx.createImageData(size, size);
  const data = img.data;
  const rim = 0.26;

  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const u = x / (size - 1);
      const v = y / (size - 1);

      let dx = 0;
      let dy = 0;

      if (u < rim) dx = -Math.sin(((rim - u) / rim) * (Math.PI / 2));
      else if (u > 1 - rim) dx = Math.sin(((u - (1 - rim)) / rim) * (Math.PI / 2));

      if (v < rim) dy = -Math.sin(((rim - v) / rim) * (Math.PI / 2));
      else if (v > 1 - rim) dy = Math.sin(((v - (1 - rim)) / rim) * (Math.PI / 2));

      const idx = (y * size + x) * 4;
      data[idx] = Math.round(128 + dx * 124);
      data[idx + 1] = Math.round(128 + dy * 124);
      data[idx + 2] = 128;
      data[idx + 3] = 255;
    }
  }

  ctx.putImageData(img, 0, 0);
  return canvas.toDataURL('image/png');
}

export function LiquidGlassFilter() {
  const [mapUrl, setMapUrl] = useState<string>('');

  useEffect(() => {
    setMapUrl(buildLiquidLensMap(128));
  }, []);

  if (!mapUrl) return null;

  return (
    <svg
      aria-hidden="true"
      style={{ position: 'fixed', width: 0, height: 0, pointerEvents: 'none' }}
    >
      <defs>
        <filter
          id="nova-liquid-glass"
          x="0%"
          y="0%"
          width="100%"
          height="100%"
          colorInterpolationFilters="sRGB"
        >
          <feImage
            href={mapUrl}
            x="0"
            y="0"
            width="100%"
            height="100%"
            preserveAspectRatio="none"
            result="lensMap"
          />
          <feDisplacementMap
            in="SourceGraphic"
            in2="lensMap"
            scale="26"
            xChannelSelector="R"
            yChannelSelector="G"
            result="refracted"
          />
          <feColorMatrix in="refracted" type="saturate" values="1.45" />
        </filter>
      </defs>
    </svg>
  );
}
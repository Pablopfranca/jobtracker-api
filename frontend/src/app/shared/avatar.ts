/** Matiz (0–359) estável para um nome, usado para diferenciar visualmente avatares de empresas. */
export function avatarHue(name: string | null | undefined): number {
  let hash = 0;
  for (const char of (name ?? '').trim().toLowerCase()) {
    hash = (hash * 31 + char.charCodeAt(0)) % 360;
  }
  return hash;
}

/** Normaliza um endereço digitado pelo usuário e só aceita http(s); caso contrário retorna null. */
export function safeHttpUrl(value: string | null | undefined): string | null {
  const text = value?.trim();
  if (!text) return null;
  try {
    const url = new URL(
      text.startsWith('//')
        ? 'https:' + text
        : /^[a-z][a-z\d+.-]*:/i.test(text)
          ? text
          : 'https://' + text,
    );
    return url.protocol === 'https:' || url.protocol === 'http:' ? url.href : null;
  } catch {
    return null;
  }
}

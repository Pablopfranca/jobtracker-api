export const MAX_RESUME_SIZE = 5 * 1024 * 1024;

export function resumeFileError(file: File | null): string {
  if (!file) return '';
  if (!file.name.toLowerCase().endsWith('.pdf')) return 'Selecione um currículo em PDF.';
  if (file.name.length > 180) return 'O nome do arquivo deve ter até 180 caracteres.';
  if (!file.size) return 'O arquivo está vazio. Selecione um PDF válido.';
  if (file.size > MAX_RESUME_SIZE) return 'O currículo deve ter até 5 MB.';
  return '';
}

export function applicationWithResume(application: unknown, file: File | null): unknown {
  if (!file) return application;
  const body = new FormData();
  body.append('application', new Blob([JSON.stringify(application)], { type: 'application/json' }));
  body.append('resume', file);
  return body;
}

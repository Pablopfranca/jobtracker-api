import { Company } from '../api';
import { ListFilter, ListSort, compareText } from './list-state';

export const companySorts: ListSort<Company>[] = [
  { value: 'newest', label: 'Cadastro mais recente', compare: (a, b) => b.id - a.id },
  { value: 'oldest', label: 'Cadastro mais antigo', compare: (a, b) => a.id - b.id },
  {
    value: 'name',
    label: 'Nome: A–Z',
    compare: (a, b) => compareText(a.name, b.name) || a.id - b.id,
  },
  {
    value: 'name-desc',
    label: 'Nome: Z–A',
    compare: (a, b) => compareText(b.name, a.name) || a.id - b.id,
  },
  {
    value: 'author',
    label: 'Responsável pelo cadastro: A–Z',
    compare: (a, b) =>
      compareText(a.createdByName ?? 'Conta excluída', b.createdByName ?? 'Conta excluída') ||
      a.id - b.id,
  },
];

export const approvalFilter: ListFilter = {
  key: 'status',
  label: 'Situação',
  allLabel: 'Todas as situações',
  options: [
    { value: 'APPROVED', label: 'Aprovadas' },
    { value: 'PENDING', label: 'Aguardando aprovação' },
    { value: 'REJECTED', label: 'Rejeitadas' },
  ],
};

export function companySearchText(company: Company) {
  return `${company.id} ${company.name} ${company.cnpj ?? ''} ${(company.cnpj ?? '').replace(/\D/g, '')} ${company.website ?? ''} ${company.description ?? ''} ${company.createdByName ?? ''} ${company.reviewNotes ?? ''}`;
}

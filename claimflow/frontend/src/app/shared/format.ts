import { Pipe, PipeTransform } from '@angular/core';
import { Money } from '../api/generated';

const formatters = new Map<string, Intl.NumberFormat>();

export function formatMoney(amount: number | undefined | null, currency: string): string {
  if (amount === undefined || amount === null) {
    return '—';
  }
  let fmt = formatters.get(currency);
  if (!fmt) {
    fmt = new Intl.NumberFormat('en-SG', { style: 'currency', currency, currencyDisplay: 'code' });
    formatters.set(currency, fmt);
  }
  return fmt.format(amount);
}

@Pipe({ name: 'money' })
export class MoneyPipe implements PipeTransform {
  transform(value: Money | undefined | null): string {
    return value ? formatMoney(value.amount, value.currency) : '—';
  }
}

@Pipe({ name: 'label' })
export class LabelPipe implements PipeTransform {
  /** AWAITING_INFORMATION → Awaiting information */
  transform(value: string | undefined | null): string {
    if (!value) {
      return '';
    }
    const words = value.toLowerCase().replace(/_/g, ' ');
    return words.charAt(0).toUpperCase() + words.slice(1);
  }
}

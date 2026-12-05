import { describe, expect, it } from 'vitest';
import { formatMoney, LabelPipe, MoneyPipe } from './format';

describe('formatting', () => {
  it('formats money with the currency code and never mixes currencies', () => {
    expect(formatMoney(4200, 'SGD')).toContain('SGD');
    expect(formatMoney(4200, 'SGD')).toContain('4,200.00');
    expect(new MoneyPipe().transform({ amount: 12500000, currency: 'IDR' })).toContain('IDR');
    expect(formatMoney(undefined, 'SGD')).toBe('—');
  });

  it('humanises enum labels', () => {
    expect(new LabelPipe().transform('AWAITING_INFORMATION')).toBe('Awaiting information');
    expect(new LabelPipe().transform(undefined)).toBe('');
  });
});

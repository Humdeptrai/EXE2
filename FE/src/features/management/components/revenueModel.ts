export type RevenueBucket = { date: string; fees: number; refunds: number; topups: number };

/** Real future-dated entries count; empty future days are not invented zero activity. */
export function buildRevenueSeries(days: RevenueBucket[], today: string) {
  let cumulativeFees = 0, cumulativeTopups = 0;
  const rows = [...days].sort((a, b) => a.date.localeCompare(b.date)).map(day => {
    const netFees = day.fees - day.refunds;
    cumulativeFees += netFees;
    cumulativeTopups += day.topups;
    return { ...day, netFees, cumulativeFees, cumulativeTopups,
      available: day.date <= today || day.fees !== 0 || day.refunds !== 0 || day.topups !== 0 };
  });
  return { rows, totalFees: cumulativeFees, totalTopups: cumulativeTopups };
}

/** One VNĐ scale for daily bars and cumulative line, including negative net-fee days. */
export function revenueScale(values: number[]) {
  const minimum = Math.min(0, ...values), maximum = Math.max(0, ...values);
  const rough = (maximum - minimum || 1000) / 5;
  const unit = 10 ** Math.floor(Math.log10(rough));
  const step = Math.max(1, ([1, 2, 2.5, 5, 10].find(n => n * unit >= rough) || 10) * unit);
  const min = Math.floor(minimum / step) * step;
  const max = maximum === minimum ? min + step * 5 : Math.ceil(maximum / step) * step;
  const ticks = Array.from({ length: Math.round((max - min) / step) + 1 }, (_, i) => min + i * step);
  return { min, max, ticks };
}

export function RowNumberHeader() {
  return <th scope="col" className="op-row-number" aria-label="Số thứ tự">STT</th>;
}

export function RowNumberCell({ index, page = 0, size = 10 }: { index: number; page?: number; size?: number }) {
  return <td className="op-row-number">{page * size + index + 1}</td>;
}

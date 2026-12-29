using System;
using System.Collections.Generic;
using StreamDockWinUI.ViewModels;

namespace StreamDockWinUI.Services
{
    public readonly record struct DeckCellPlacement(
        int Position,
        int Row,
        int Col,
        int ColSpan,
        int RowSpan,
        ButtonModel? Button);

    /// <summary>
    /// Calcula la ubicación 2D de la cuadrícula del Deck respetando ColSpan y RowSpan
    /// con expansión automática multidireccional hacia los espacios libres más cercanos
    /// sin alterar la posición original del botón ni pisar otros botones configurados.
    /// </summary>
    public static class DeckGridLayoutHelper
    {
        public static List<DeckCellPlacement> ComputePlacements(
            int rows,
            int cols,
            IReadOnlyDictionary<int, ButtonModel> byPos)
        {
            int safeRows = Math.Max(1, rows);
            int safeCols = Math.Max(1, cols);
            int totalSlots = safeRows * safeCols;

            var occupied = new HashSet<int>();
            var activePositions = new List<int>();

            // 1) Reservar anclas de botones activos (configurados o con tamaño > 1x1)
            for (int pos = 0; pos < totalSlots; pos++)
            {
                if (byPos.TryGetValue(pos, out var btn) && IsTileActive(btn))
                {
                    occupied.Add(pos);
                    activePositions.Add(pos);
                }
            }

            var placements = new List<DeckCellPlacement>(totalSlots);

            // 2) Expandir cada botón activo hacia los espacios libres más cercanos
            foreach (int pos in activePositions)
            {
                var btn = byPos[pos];
                int anchorRow = pos / safeCols;
                int anchorCol = pos % safeCols;
                int reqColSpan = Math.Clamp(btn.ColSpan, 1, 4);
                int reqRowSpan = Math.Clamp(btn.RowSpan, 1, 4);

                DeckCellPlacement placement = (reqColSpan == 1 && reqRowSpan == 1)
                    ? new DeckCellPlacement(pos, anchorRow, anchorCol, 1, 1, btn)
                    : FindBestSpanRect(anchorRow, anchorCol, reqColSpan, reqRowSpan, safeRows, safeCols, occupied, btn);

                for (int rr = placement.Row; rr < placement.Row + placement.RowSpan; rr++)
                {
                    for (int cc = placement.Col; cc < placement.Col + placement.ColSpan; cc++)
                    {
                        occupied.Add(rr * safeCols + cc);
                    }
                }
                placements.Add(placement);
            }

            // 3) Emitir celdas vacías restantes
            for (int pos = 0; pos < totalSlots; pos++)
            {
                if (!occupied.Contains(pos))
                {
                    placements.Add(new DeckCellPlacement(pos, pos / safeCols, pos % safeCols, 1, 1, null));
                }
            }

            placements.Sort((a, b) => a.Position.CompareTo(b.Position));
            return placements;
        }

        /// <summary>
        /// Aplica las coordenadas y spans calculados a los ButtonModel visibles del editor PC,
        /// marcando como IsCoveredBySpan las celdas vacías absorbidas por un botón expandido.
        /// </summary>
        public static void ApplyLayout(int rows, int cols, IEnumerable<ButtonModel> gridButtons)
        {
            int safeRows = Math.Max(1, rows);
            int safeCols = Math.Max(1, cols);
            var byPos = new Dictionary<int, ButtonModel>();
            var list = new List<ButtonModel>();
            foreach (var btn in gridButtons)
            {
                list.Add(btn);
                byPos[btn.Position] = btn;
            }

            if (list.Count == 0) return;

            var placements = ComputePlacements(safeRows, safeCols, byPos);
            var placementByPos = new Dictionary<int, DeckCellPlacement>(placements.Count);
            foreach (var p in placements)
            {
                placementByPos[p.Position] = p;
            }

            foreach (var btn in list)
            {
                if (placementByPos.TryGetValue(btn.Position, out var p))
                {
                    btn.LayoutRow = p.Row;
                    btn.LayoutCol = p.Col;
                    btn.LayoutColSpan = p.ColSpan;
                    btn.LayoutRowSpan = p.RowSpan;
                    btn.IsCoveredBySpan = false;
                }
                else
                {
                    btn.LayoutRow = btn.Position / safeCols;
                    btn.LayoutCol = btn.Position % safeCols;
                    btn.LayoutColSpan = 1;
                    btn.LayoutRowSpan = 1;
                    btn.IsCoveredBySpan = true;
                }
            }
        }

        private static bool IsTileActive(ButtonModel btn) =>
            btn.IsConfigured || btn.ColSpan > 1 || btn.RowSpan > 1;

        private static DeckCellPlacement FindBestSpanRect(
            int anchorRow,
            int anchorCol,
            int requestedColSpan,
            int requestedRowSpan,
            int rows,
            int cols,
            HashSet<int> occupied,
            ButtonModel btn)
        {
            int maxW = Math.Clamp(requestedColSpan, 1, cols);
            int maxH = Math.Clamp(requestedRowSpan, 1, rows);

            int bestRow = anchorRow;
            int bestCol = anchorCol;
            int bestW = 1;
            int bestH = 1;
            int bestArea = 1;
            int bestDimDiff = (maxW - 1) + (maxH - 1);
            int bestShiftScore = 0;

            for (int h = maxH; h >= 1; h--)
            {
                int minStartRow = Math.Max(0, anchorRow - h + 1);
                int maxStartRow = Math.Min(anchorRow, rows - h);
                if (minStartRow > maxStartRow) continue;

                for (int w = maxW; w >= 1; w--)
                {
                    int area = w * h;
                    if (area < bestArea) continue;

                    int minStartCol = Math.Max(0, anchorCol - w + 1);
                    int maxStartCol = Math.Min(anchorCol, cols - w);
                    if (minStartCol > maxStartCol) continue;

                    int dimDiff = (maxW - w) + (maxH - h);

                    for (int sr = maxStartRow; sr >= minStartRow; sr--)
                    {
                        for (int sc = maxStartCol; sc >= minStartCol; sc--)
                        {
                            int shiftScore = (anchorCol - sc) + (anchorRow - sr);
                            bool isBetter = area > bestArea
                                || (area == bestArea && dimDiff < bestDimDiff)
                                || (area == bestArea && dimDiff == bestDimDiff && shiftScore < bestShiftScore);
                            if (!isBetter) continue;

                            bool fits = true;
                            for (int rr = sr; rr < sr + h && fits; rr++)
                            {
                                for (int cc = sc; cc < sc + w; cc++)
                                {
                                    if (rr == anchorRow && cc == anchorCol) continue;
                                    if (occupied.Contains(rr * cols + cc))
                                    {
                                        fits = false;
                                        break;
                                    }
                                }
                            }

                            if (fits)
                            {
                                bestRow = sr;
                                bestCol = sc;
                                bestW = w;
                                bestH = h;
                                bestArea = area;
                                bestDimDiff = dimDiff;
                                bestShiftScore = shiftScore;
                            }
                        }
                    }
                }
            }

            return new DeckCellPlacement(
                anchorRow * cols + anchorCol,
                bestRow,
                bestCol,
                bestW,
                bestH,
                btn);
        }
    }
}

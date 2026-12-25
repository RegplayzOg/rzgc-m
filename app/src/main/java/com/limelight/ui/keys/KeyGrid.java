package com.limelight.ui.keys;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

class KeyGrid extends ViewGroup {
    private static final class Cell {
        View view;
        int row;
        int start;
        int span;
        int columns;
    }

    private final Map<String, View> named = new HashMap<>();
    private final List<Cell> cells = new ArrayList<>();
    private final Set<View> fullWidth = new HashSet<>();
    private String[] wideRows;
    private String[] narrowRows;
    private int wideFlow;
    private int narrowFlow;
    private int minCellWidth;
    private int minRowHeight;
    private int[] rowTops = new int[1];

    KeyGrid(Context context) {
        super(context);
        setMotionEventSplittingEnabled(true);
        minRowHeight = PanelStyle.dp(context, 44 + PanelStyle.GAP_DP);
    }

    void setMinRowHeight(int px) {
        if (px != minRowHeight) {
            minRowHeight = px;
            requestLayout();
        }
    }

    <T extends View> T add(String name, T view) {
        named.put(name, view);
        addView(view);
        return view;
    }

    void addFullWidth(View view) {
        fullWidth.add(view);
        addView(view);
    }

    boolean has(String name) {
        return named.containsKey(name);
    }

    void setRows(String[] wide, String[] narrow) {
        wideRows = wide;
        narrowRows = narrow;
        requestLayout();
    }

    void setColumns(int wide, int narrow) {
        wideFlow = wide;
        narrowFlow = narrow;
        requestLayout();
    }

    void setPreferredRowCount(int wide, int narrow, int minCellWidthPx) {
        minCellWidth = minCellWidthPx;
        setColumns(wide, narrow);
    }

    private int arrange(int width) {
        cells.clear();
        boolean narrow = PanelGeometry.isNarrow(width, PanelStyle.density(getContext()));
        String[] rows = narrow ? narrowRows : wideRows;
        return rows != null ? arrangeRows(rows) : arrangeFlow(narrow ? narrowFlow : wideFlow, width);
    }

    private int arrangeRows(String[] rows) {
        for (int row = 0; row < rows.length; row++) {
            int first = cells.size();
            int at = 0;
            for (String token : rows[row].split(" ")) {
                int star = token.indexOf('*');
                Cell cell = new Cell();
                cell.row = row;
                cell.start = at;
                cell.span = star < 0 ? 1 : Integer.parseInt(token.substring(star + 1));
                cell.view = named.get(star < 0 ? token : token.substring(0, star));
                at += cell.span;
                if (cell.view != null) {
                    cells.add(cell);
                }
            }
            for (int i = first; i < cells.size(); i++) {
                cells.get(i).columns = at;
            }
        }
        return rows.length;
    }

    private int arrangeFlow(int target, int width) {
        List<View> shown = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i).getVisibility() != GONE) {
                shown.add(getChildAt(i));
            }
        }
        int columns = Math.max(1, target);
        if (minCellWidth > 0) {
            int needed = (shown.size() + target - 1) / target;
            columns = Math.max(1, Math.min(needed, width / minCellWidth));
        }
        int row = 0;
        int at = 0;
        for (View view : shown) {
            boolean full = fullWidth.contains(view);
            if (at == columns || full && at > 0) {
                row++;
                at = 0;
            }
            Cell cell = new Cell();
            cell.view = view;
            cell.row = row;
            cell.start = at;
            cell.span = 1;
            cell.columns = full ? 1 : columns;
            cells.add(cell);
            at = full ? columns : at + 1;
        }
        return at > 0 ? row + 1 : row;
    }

    private static int edge(int position, int columns, int width) {
        return Math.round(position * (float) width / columns);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int rows = arrange(width);
        int[] heights = new int[rows];
        for (Cell cell : cells) {
            int cellWidth = edge(cell.start + cell.span, cell.columns, width) - edge(cell.start, cell.columns, width);
            if (!(cell.view instanceof KeyButton)) {
                cell.view.measure(MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                heights[cell.row] = Math.max(heights[cell.row], cell.view.getMeasuredHeight());
            }
        }
        int spread = rows == 0 ? 0 : getSuggestedMinimumHeight() / rows;
        rowTops = new int[rows + 1];
        for (int row = 0; row < rows; row++) {
            rowTops[row + 1] = rowTops[row] + Math.max(heights[row], Math.max(minRowHeight, spread));
        }
        for (Cell cell : cells) {
            int cellWidth = edge(cell.start + cell.span, cell.columns, width) - edge(cell.start, cell.columns, width);
            cell.view.measure(MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(rowTops[cell.row + 1] - rowTops[cell.row], MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width, Math.max(rowTops[rows], getSuggestedMinimumHeight()));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        for (int i = 0; i < getChildCount(); i++) {
            boolean placed = false;
            for (Cell cell : cells) {
                placed |= cell.view == getChildAt(i);
            }
            if (!placed) {
                getChildAt(i).layout(0, 0, 0, 0);
            }
        }
        for (Cell cell : cells) {
            cell.view.layout(edge(cell.start, cell.columns, width), rowTops[cell.row],
                    edge(cell.start + cell.span, cell.columns, width), rowTops[cell.row + 1]);
        }
    }
}

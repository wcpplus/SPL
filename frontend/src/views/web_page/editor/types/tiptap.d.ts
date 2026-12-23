// src/types/tiptap.d.ts
import '@tiptap/core'

declare module '@tiptap/core' {
  interface Commands<ReturnType> {
    enhancedTable: {
      /**
       * 设置选中单元格的背景色
       */
      setCellBackgroundColor: (color: string | null) => ReturnType
      /**
       * 设置选中单元格的文本对齐方式
       */
      setCellTextAlign: (align: 'left' | 'center' | 'right') => ReturnType
      /**
       * 设置选中单元格的垂直对齐方式
       */
      setCellVerticalAlign: (align: 'top' | 'middle' | 'bottom') => ReturnType

      /**
       * 设置单元格宽度
       */
      setCellWidth: (width: number) => ReturnType

      /**
       * 设置表格宽度
       */
      setTableWidth: (width: string | number) => ReturnType

      /**
       * 批量设置/取消选中单元格内的列表（仅 CellSelection 多选单元格场景）
       */
      toggleListInCells: (listType: 'bulletList' | 'orderedList') => ReturnType
    }
  }
}

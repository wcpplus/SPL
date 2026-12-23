import pluginVue from 'eslint-plugin-vue'
import vueTsEslintConfig from '@vue/eslint-config-typescript'

export default [
  {
    name: 'app/files-to-lint',
    files: ['**/*.{ts,mts,tsx,vue}'],
  },

  {
    name: 'app/files-to-ignore',
    ignores: ['**/dist/**', '**/dist-ssr/**', '**/coverage/**'],
  },

  ...pluginVue.configs['flat/essential'],
  ...vueTsEslintConfig(),

  {
    name: 'app/unused-vars',
    rules: {
      // 认下划线前缀为"有意不使用"：抽象方法/接口要求的形参在部分实现里用不到
      // 是多态的正常现象（如 containsPoint(pt, zoom) 里椭圆用数学公式判定，与缩放无关），
      // 签名又必须与基类一致。@typescript-eslint 官方推荐用 argsIgnorePattern 表达该约定。
      '@typescript-eslint/no-unused-vars': [
        'error',
        {
          argsIgnorePattern: '^_',
          varsIgnorePattern: '^_',
          caughtErrorsIgnorePattern: '^_',
          // 形参只在"最后一个被使用的参数之后"才检查：中间位置的参数无法省略
          args: 'after-used',
        },
      ],
    },
  },
]

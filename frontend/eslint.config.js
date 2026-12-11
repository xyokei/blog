import tseslint from 'typescript-eslint'
import vue from 'eslint-plugin-vue'
import vueParser from 'vue-eslint-parser'

export default tseslint.config(
  { ignores: ['dist', 'node_modules', 'src/api/schema.d.ts'] },
  ...tseslint.configs.recommended,
  ...vue.configs['flat/recommended'],
  {
    files: ['**/*.vue'],
    languageOptions: { parser: vueParser, parserOptions: { parser: tseslint.parser } },
  },
  {
    // 分层守卫(Req 21.4):展示组件不得访问 api/stores,也不得直接发 HTTP。
    files: ['src/components/**/*.{ts,vue}'],
    rules: {
      // 只允许 `import type`(类型在运行时不存在,不会形成对 api/stores 的依赖)
      'no-restricted-imports': 'off',
      '@typescript-eslint/no-restricted-imports': [
        'error',
        {
          patterns: [
            { group: ['@/api', '@/api/*', '**/api/*'], message: '展示组件不得引入 api 层', allowTypeImports: true },
            { group: ['@/stores', '@/stores/*', '**/stores/*'], message: '展示组件不得引入 stores', allowTypeImports: true },
          ],
          paths: [{ name: 'axios', message: '展示组件不得发起 HTTP 请求' }],
        },
      ],
      'no-restricted-globals': ['error', { name: 'fetch', message: '展示组件不得发起 HTTP 请求' }],
      // 禁止十六进制颜色字面量(Req 21.3),颜色只能来自 tokens.css。
      'no-restricted-syntax': [
        'error',
        {
          selector: 'Literal[value=/#[0-9a-fA-F]{3,8}\\b/]',
          message: '禁止硬编码颜色,请使用 Design_Tokens',
        },
      ],
    },
  },
)

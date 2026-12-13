/**
 * 图片选择组件单测（文档 10.3 要求的 QuestionImagePicker.spec.ts）
 *
 * jsdom 没有 Canvas / ImageBitmap，所以这里只覆盖「进入压缩之前」的校验分支，
 * 以及初始界面必须具备的三个入口（相册 / 拍照 / 拖拽粘贴提示）。
 */

import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'

vi.mock('../imageQuestion.api', () => ({
  uploadQuestionImage: vi.fn(),
  createImageQuestionTask: vi.fn(),
  fetchImageQuestionTask: vi.fn(),
  retryImageQuestionTask: vi.fn(),
  cancelImageQuestionTask: vi.fn(),
  refreshPreviewUrl: vi.fn(),
}))

import QuestionImagePicker from '../components/QuestionImagePicker.vue'

function mountPicker() {
  return mount(QuestionImagePicker, {
    global: { plugins: [ElementPlus] },
  })
}

/** size 必须真实反映到 File.size 上，否则会掉进压缩分支（jsdom 没有 Canvas） */
function fileOf(size: number, type: string, name = 'q.png'): File {
  return new File([new Uint8Array(size)], name, { type })
}

describe('QuestionImagePicker', () => {
  it('初始状态显示相册、拍照两个入口和拖拽/粘贴提示', () => {
    const wrapper = mountPicker()
    const text = wrapper.text()
    expect(text).toContain('相册选择')
    expect(text).toContain('手机拍照')
    expect(text).toContain('Ctrl+V')
    expect(wrapper.find('[data-test="picker-drop"]').exists()).toBe(true)
  })

  it('拍照输入框带 capture=environment，移动端才会调起后置摄像头', () => {
    const wrapper = mountPicker()
    const camera = wrapper.find('[data-test="camera-input"]')
    expect(camera.exists()).toBe(true)
    expect(camera.attributes('capture')).toBe('environment')
    expect(camera.attributes('accept')).toBe('image/jpeg,image/png')
  })

  it('拒绝非 JPG/PNG：直接进入 ERROR，不发起上传', async () => {
    const wrapper = mountPicker()
    await wrapper.vm.acceptFile(fileOf(1024, 'application/pdf', 'q.pdf'))
    await wrapper.vm.$nextTick()

    expect(wrapper.vm.state.stage).toBe('ERROR')
    expect(wrapper.vm.state.errorMessage).toContain('只支持 JPG / PNG')
  })

  it('拒绝超过 10MB 的图片', async () => {
    const wrapper = mountPicker()
    await wrapper.vm.acceptFile(fileOf(11 * 1024 * 1024, 'image/png'))
    await wrapper.vm.$nextTick()

    expect(wrapper.vm.state.stage).toBe('ERROR')
    expect(wrapper.vm.state.errorMessage).toContain('10MB')
  })

  it('暴露给父组件的 reset 能把状态清回 IDLE', async () => {
    const wrapper = mountPicker()
    await wrapper.vm.acceptFile(fileOf(1024, 'application/pdf', 'q.pdf'))
    await wrapper.vm.$nextTick()
    expect(wrapper.vm.state.stage).toBe('ERROR')

    wrapper.vm.reset()
    await wrapper.vm.$nextTick()
    expect(wrapper.vm.state.stage).toBe('IDLE')
  })
})
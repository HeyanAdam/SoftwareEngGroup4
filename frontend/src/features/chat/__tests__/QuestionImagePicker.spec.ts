/**
 * 图片选择组件单测（文档 10.3 要求的 QuestionImagePicker.spec.ts）
 *
 * jsdom 没有 Canvas / ImageBitmap，所以这里只覆盖「进入压缩之前」的校验分支，
 * 以及图片入口已收敛到父级对话框内、不再保留手机拍照和重复相册入口。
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
  it('未选择文件时只显示读取态，不再重复放置相册和拍照入口', () => {
    const wrapper = mountPicker()
    const text = wrapper.text()
    expect(text).toContain('正在读取图片')
    expect(text).not.toContain('相册选择')
    expect(text).not.toContain('手机拍照')
    expect(wrapper.find('[data-test="camera-input"]').exists()).toBe(false)
  })

  it('没有移动端拍照输入框，桌面端不会展示不可用的相机能力', () => {
    const wrapper = mountPicker()
    expect(wrapper.find('input[capture]').exists()).toBe(false)
    expect(wrapper.find('[data-test="album-input"]').exists()).toBe(false)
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

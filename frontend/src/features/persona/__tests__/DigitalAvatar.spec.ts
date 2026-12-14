// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

const runtimeMocks = vi.hoisted(() => ({
  init: vi.fn(),
  setMode: vi.fn(),
  setState: vi.fn(),
  resize: vi.fn(),
  destroy: vi.fn(),
  pulseMouth: vi.fn(),
}))

vi.mock('../live2d/live2d.runtime', () => ({
  PersonaLive2DRuntime: class {
    error = ''
    init = runtimeMocks.init
    setMode = runtimeMocks.setMode
    setState = runtimeMocks.setState
    resize = runtimeMocks.resize
    destroy = runtimeMocks.destroy
    pulseMouth = runtimeMocks.pulseMouth
  },
}))

import DigitalAvatar from '../components/DigitalAvatar.vue'

describe('DigitalAvatar 青春学生 Live2D', () => {
  it('默认加载 student_hiyori，并响应模式与交互状态', async () => {
    runtimeMocks.init.mockResolvedValue(true)
    const wrapper = mount(DigitalAvatar, {
      props: { mode: 'gentle', state: 'speaking', size: 'lg' },
      attachTo: document.body,
    })
    await flushPromises()

    expect(runtimeMocks.init).toHaveBeenCalledWith(expect.objectContaining({
      avatarKey: 'student_hiyori',
      mode: 'gentle',
      state: 'speaking',
    }))
    expect(wrapper.classes()).toContain('digital-avatar--gentle')
    expect(wrapper.text()).toContain('温柔模式')
    expect(wrapper.find('.student-avatar').exists()).toBe(false)

    await wrapper.setProps({ mode: 'scholar', state: 'listening' })
    expect(runtimeMocks.setMode).toHaveBeenCalledWith('scholar')
    expect(runtimeMocks.setState).toHaveBeenCalledWith('listening')
    expect(wrapper.classes()).toContain('digital-avatar--scholar')
    expect(wrapper.text()).toContain('学霸模式')
    wrapper.unmount()
  })

  it('Live2D 加载失败时降级为校园学生 SVG', async () => {
    runtimeMocks.init.mockResolvedValueOnce(false)
    const wrapper = mount(DigitalAvatar, {
      props: { mode: 'strict', state: 'idle', size: 'sm' },
    })
    await flushPromises()
    expect(wrapper.find('.student-avatar').exists()).toBe(true)
    expect(wrapper.find('.student-avatar').classes()).toContain('student-avatar--strict')
    expect(wrapper.find('.digital-avatar__mode-badge').exists()).toBe(false)
    wrapper.unmount()
  })
})

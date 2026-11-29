<script setup lang="ts">
const {
  text,
  icon = 'i-lucide-info',
  label = 'Pokaż opis',
  size = 'xs'
} = defineProps<{
  text: string
  icon?: string
  label?: string
  size?: 'xs' | 'sm' | 'lg'
}>()
</script>

<template>
  <UPopover :content="{ side: 'top', align: 'start' }">
    <UButton
      color="neutral"
      variant="ghost"
      :size
      :icon
      class="shrink-0 text-muted"
      :class="{ 'px-1': size === 'xs' }"
      :aria-label="label"
    />

    <template #content>
      <p class="max-w-72 px-3 py-2 text-sm wrap-break-word whitespace-pre-line text-default">
        {{ text }}
      </p>
    </template>
  </UPopover>
</template>

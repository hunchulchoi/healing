<script setup lang="ts">
import { useRoute } from 'vue-router';
import ShopDetailBody from '../components/ShopDetailBody.vue';

const route = useRoute();
</script>

<template>
  <ShopDetailBody :id="route.params.id" />
</template>
